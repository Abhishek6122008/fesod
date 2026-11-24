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

import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.stream.Stream;
import org.apache.fesod.sheet.enums.CellDataTypeEnum;
import org.apache.fesod.sheet.metadata.GlobalConfiguration;
import org.apache.fesod.sheet.metadata.data.ReadCellData;
import org.apache.fesod.sheet.metadata.data.WriteCellData;
import org.apache.fesod.sheet.testkit.Tags;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests {@link DurationStringConverter}.
 */
@Tag(Tags.UNIT)
class DurationStringConverterTest {

    private static final GlobalConfiguration GLOBAL_CONFIGURATION = new GlobalConfiguration();
    private final DurationStringConverter converter = new DurationStringConverter();

    @Test
    void supportKeys() {
        Assertions.assertEquals(Duration.class, converter.supportJavaTypeKey());
        Assertions.assertEquals(CellDataTypeEnum.STRING, converter.supportExcelTypeKey());
    }

    @ParameterizedTest
    @CsvSource({
        "PT0S, 0",
        "PT1H30M, 5400000",
        "PT-1H-30M, -5400000",
        "PT51H, 183600000",
        "PT0.001S, 1",
        "PT-0.5S, -500",
        "PT-1.5S, -1500"
    })
    void convertToExcelDataWritesIsoText(String expected, long millis) {
        WriteCellData<?> written = converter.convertToExcelData(Duration.ofMillis(millis), null, GLOBAL_CONFIGURATION);

        Assertions.assertEquals(CellDataTypeEnum.STRING, written.getType());
        Assertions.assertEquals(expected, written.getStringValue());
    }

    @ParameterizedTest
    @MethodSource("sampleDurations")
    void convertRoundTrip(Duration duration) {
        WriteCellData<?> written = converter.convertToExcelData(duration, null, GLOBAL_CONFIGURATION);
        Duration actual =
                converter.convertToJavaData(new ReadCellData<>(written.getStringValue()), null, GLOBAL_CONFIGURATION);

        Assertions.assertEquals(duration, actual);
    }

    @ParameterizedTest
    @CsvSource({
        "PT1H30M, 5400000",
        "P2DT3H, 183600000",
        "pt15m, 900000",
        "+PT1H, 3600000",
        "-PT1H, -3600000",
        "'PT0,5S', 500",
        "PT-0.5S, -500",
        "PT-00.25S, -250",
        "-PT-0.5S, 500",
        "PT-1M-0.5S, -60500",
        "PT1M-0.5S, 59500",
        "PT1H-0.001S, 3599999"
    })
    void convertToJavaDataParsesIsoText(String text, long expectedMillis) {
        Duration actual = converter.convertToJavaData(new ReadCellData<>(text), null, GLOBAL_CONFIGURATION);

        Assertions.assertEquals(Duration.ofMillis(expectedMillis), actual);
    }

    @Test
    void convertToJavaDataKeepsNanosecondPrecision() {
        Duration actual =
                converter.convertToJavaData(new ReadCellData<>("PT-0.000000001S"), null, GLOBAL_CONFIGURATION);

        Assertions.assertEquals(Duration.ofNanos(-1), actual);
    }

    @Test
    void convertToJavaDataTrimsSurroundingWhitespace() {
        Duration actual = converter.convertToJavaData(new ReadCellData<>("  PT1H30M\t"), null, GLOBAL_CONFIGURATION);

        Assertions.assertEquals(Duration.ofMinutes(90), actual);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t"})
    void convertToJavaDataReturnsNullForBlankText(String text) {
        Assertions.assertNull(converter.convertToJavaData(new ReadCellData<>(text), null, GLOBAL_CONFIGURATION));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1h30m", "01:30:00", "90", "PT", "P", "PT1.5H", "P1Y", "not-a-duration"})
    void convertToJavaDataRejectsInvalidText(String text) {
        Assertions.assertThrows(
                DateTimeParseException.class,
                () -> converter.convertToJavaData(new ReadCellData<>(text), null, GLOBAL_CONFIGURATION));
    }

    /**
     * JDK 8 parses these texts with the sign of the zero seconds fraction dropped (JDK-8054978). The correction is
     * only applied on such runtimes, so it is verified here directly against the values that JDK 8 returns.
     */
    @ParameterizedTest
    @CsvSource({
        "PT-0.5S, 500, -500",
        "PT-00.25S, 250, -250",
        "-PT-0.5S, -500, 500",
        "PT-1M-0.5S, -59500, -60500",
        "-PT-1M-0.5S, 59500, 60500",
        "PT1H-0.001S, 3600001, 3599999",
        "'pt-0,5s', 500, -500"
    })
    void restoreNegativeZeroSecondsSignCorrectsJdk8ParseResult(String text, long jdk8Millis, long expectedMillis) {
        Duration actual = DurationStringConverter.restoreNegativeZeroSecondsSign(text, Duration.ofMillis(jdk8Millis));

        Assertions.assertEquals(Duration.ofMillis(expectedMillis), actual);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT-1.5S", "PT0.5S", "PT-0S", "PT-0.S", "PT1H", "PT-10.5S", "PT-30M"})
    void restoreNegativeZeroSecondsSignLeavesOtherTextUnchanged(String text) {
        Duration parsed = Duration.parse(text);

        Assertions.assertSame(parsed, DurationStringConverter.restoreNegativeZeroSecondsSign(text, parsed));
    }

    static Stream<Duration> sampleDurations() {
        return Stream.of(
                Duration.ZERO,
                Duration.ofMinutes(90),
                Duration.ofMinutes(-90),
                Duration.ofDays(2).plusHours(3),
                Duration.ofDays(-400),
                Duration.ofMillis(1),
                Duration.ofNanos(1),
                Duration.ofNanos(-1),
                Duration.ofMillis(-500),
                Duration.ofMillis(-59500),
                Duration.ofMillis(-60500),
                Duration.ofSeconds(-3600, 1),
                Duration.ofSeconds(Long.MAX_VALUE, 999_999_999),
                Duration.ofSeconds(Long.MIN_VALUE));
    }
}
