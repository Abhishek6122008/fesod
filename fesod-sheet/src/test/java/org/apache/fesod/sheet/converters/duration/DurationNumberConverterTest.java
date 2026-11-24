/*
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.  You may obtain a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */

package org.apache.fesod.sheet.converters.duration;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import org.apache.fesod.sheet.enums.CellDataTypeEnum;
import org.apache.fesod.sheet.metadata.GlobalConfiguration;
import org.apache.fesod.sheet.metadata.data.ReadCellData;
import org.apache.fesod.sheet.metadata.data.WriteCellData;
import org.apache.fesod.sheet.metadata.property.ExcelContentProperty;
import org.apache.fesod.sheet.metadata.property.NumberFormatProperty;
import org.apache.fesod.sheet.testkit.Tags;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests {@link DurationNumberConverter}.
 */
@Tag(Tags.UNIT)
class DurationNumberConverterTest {

    private static final GlobalConfiguration GLOBAL_CONFIGURATION = new GlobalConfiguration();
    private static final BigDecimal MILLIS_PER_DAY = BigDecimal.valueOf(86_400_000L);
    private final DurationNumberConverter converter = new DurationNumberConverter();

    @Test
    void supportKeys() {
        Assertions.assertEquals(Duration.class, converter.supportJavaTypeKey());
        Assertions.assertEquals(CellDataTypeEnum.NUMBER, converter.supportExcelTypeKey());
    }

    @ParameterizedTest
    @CsvSource({
        "0, 0",
        "0.0625, 5400000",
        "-0.0625, -5400000",
        "0.5, 43200000",
        "1, 86400000",
        "1.5, 129600000",
        "2.125, 183600000",
        "1.15740740740741E-08, 1",
        "0.0000115740740740741, 1000",
        "-1.15740740740741E-08, -1"
    })
    void convertToJavaDataReadsDaysAsDuration(String days, long expectedMillis) {
        Duration actual = read(new BigDecimal(days));

        Assertions.assertEquals(Duration.ofMillis(expectedMillis), actual);
    }

    /**
     * A day has a factor of 3 in its millisecond count, so an exact half millisecond cannot be written as a decimal
     * number of days; the inputs stay clear of the tie.
     */
    @ParameterizedTest
    @CsvSource({"0.4999, 0", "0.5001, 1", "1.4999, 1", "1.5001, 2", "-0.4999, 0", "-0.5001, -1", "-1.5001, -2"})
    void convertToJavaDataRoundsToNearestMillisecond(String millis, long expectedMillis) {
        BigDecimal days = new BigDecimal(millis).divide(MILLIS_PER_DAY, MathContext.DECIMAL128);

        Assertions.assertEquals(Duration.ofMillis(expectedMillis), read(days));
    }

    @Test
    void convertToJavaDataRejectsValuesOutsideTheDurationRange() {
        Assertions.assertThrows(ArithmeticException.class, () -> read(new BigDecimal("1E20")));
    }

    @ParameterizedTest
    @CsvSource({
        "PT0S, 0",
        "PT1H30M, 0.0625",
        "PT-1H-30M, -0.0625",
        "PT12H, 0.5",
        "PT24H, 1",
        "PT36H, 1.5",
        "PT51H, 2.125",
        "PT-876000H, -36500"
    })
    void convertToExcelDataWritesDays(String duration, String expectedDays) {
        WriteCellData<?> written = converter.convertToExcelData(Duration.parse(duration), null, GLOBAL_CONFIGURATION);

        Assertions.assertEquals(CellDataTypeEnum.NUMBER, written.getType());
        Assertions.assertEquals(0, new BigDecimal(expectedDays).compareTo(written.getNumberValue()));
        Assertions.assertNull(written.getWriteCellStyle());
    }

    @ParameterizedTest
    @CsvSource({
        "1499999, 1",
        "1500000, 2",
        "-1499999, -1",
        "-1500000, -2",
        "1, 0",
        "-1, 0",
        // Duration#toMillis() returns -57283 on JDK 8 and -57282 on JDK 9+ for this value.
        "-57282645800, -57283"
    })
    void convertToExcelDataRoundsToNearestMillisecond(long nanos, long expectedMillis) {
        WriteCellData<?> written = converter.convertToExcelData(Duration.ofNanos(nanos), null, GLOBAL_CONFIGURATION);

        Assertions.assertEquals(Duration.ofMillis(expectedMillis), read(written.getNumberValue()));
    }

    @Test
    void convertRoundTripKeepsEveryMillisecondAcrossTheFirstHundredSeconds() {
        LongStream.rangeClosed(-100_000, 100_000).forEach(millis -> assertStoredRoundTrip(Duration.ofMillis(millis)));
    }

    @ParameterizedTest
    @MethodSource("sampleDurations")
    void convertRoundTripKeepsMilliseconds(Duration duration) {
        assertStoredRoundTrip(duration);
    }

    @Test
    void convertToExcelDataAppliesNumberFormat() {
        ExcelContentProperty contentProperty = new ExcelContentProperty();
        contentProperty.setNumberFormatProperty(new NumberFormatProperty("[h]:mm:ss", RoundingMode.HALF_UP));

        WriteCellData<?> written =
                converter.convertToExcelData(Duration.ofHours(30), contentProperty, GLOBAL_CONFIGURATION);

        Assertions.assertEquals(0, new BigDecimal("1.25").compareTo(written.getNumberValue()));
        Assertions.assertEquals(
                "[h]:mm:ss", written.getWriteCellStyle().getDataFormatData().getFormat());
    }

    @Test
    void convertIgnores1904Windowing() {
        GlobalConfiguration configuration = new GlobalConfiguration();
        configuration.setUse1904windowing(Boolean.TRUE);

        WriteCellData<?> written = converter.convertToExcelData(Duration.ofMinutes(90), null, configuration);
        Duration actual =
                converter.convertToJavaData(new ReadCellData<>(written.getNumberValue()), null, configuration);

        Assertions.assertEquals(0, new BigDecimal("0.0625").compareTo(written.getNumberValue()));
        Assertions.assertEquals(Duration.ofMinutes(90), actual);
    }

    /**
     * Writes the duration, stores the number as the double that xlsx and xls files hold, and reads it back.
     */
    private void assertStoredRoundTrip(Duration duration) {
        WriteCellData<?> written = converter.convertToExcelData(duration, null, GLOBAL_CONFIGURATION);
        BigDecimal stored = BigDecimal.valueOf(written.getNumberValue().doubleValue());

        Assertions.assertEquals(duration, read(stored), () -> "stored as " + stored);
    }

    private Duration read(BigDecimal days) {
        return converter.convertToJavaData(new ReadCellData<>(days), null, GLOBAL_CONFIGURATION);
    }

    static Stream<Duration> sampleDurations() {
        return Stream.of(
                Duration.ofMillis(1),
                Duration.ofMillis(-1),
                Duration.ofHours(23).plusMinutes(59).plusSeconds(59).plusMillis(999),
                Duration.ofDays(1).plusMillis(1),
                Duration.ofDays(-1).minusMillis(1),
                Duration.ofDays(365).plusMillis(123),
                Duration.ofDays(36_525).plusMillis(1),
                Duration.ofDays(1_000_000).minusMillis(1),
                Duration.ofDays(-1_000_000).plusMillis(1));
    }
}
