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

import java.io.File;
import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import lombok.Data;
import org.apache.fesod.sheet.annotation.ExcelProperty;
import org.apache.fesod.sheet.annotation.format.NumberFormat;
import org.apache.fesod.sheet.exception.ExcelDataConvertException;
import org.apache.fesod.sheet.testkit.Tags;
import org.apache.fesod.sheet.testkit.assertions.ExcelAssertions;
import org.apache.fesod.sheet.testkit.base.AbstractExcelTest;
import org.apache.fesod.sheet.testkit.enums.ExcelFormat;
import org.apache.fesod.sheet.testkit.helpers.RoundTripHelper;
import org.apache.fesod.sheet.testkit.params.ExcelFormatSource;
import org.apache.fesod.sheet.testkit.params.FormatScope;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;

/**
 * Round trips for the Duration converters. Without configuration, a Duration field is written as ISO-8601 text and read
 * back from text or numeric cells; {@link DurationNumberConverter} can be selected per field to write native Excel
 * day fractions instead.
 */
@Tag(Tags.ROUND_TRIP)
class DurationConverterRoundTripTest extends AbstractExcelTest {

    private static final List<Duration> SAMPLES = Arrays.asList(
            Duration.ZERO,
            Duration.ofMinutes(90),
            Duration.ofMinutes(-90),
            Duration.ofDays(2).plusHours(3),
            Duration.ofMillis(1),
            Duration.ofNanos(1),
            Duration.ofMillis(-500),
            Duration.ofMillis(-60500));

    @ParameterizedTest
    @ExcelFormatSource
    void roundTripsDurationsAndNullFieldsWithoutCustomRegistration(ExcelFormat format) throws Exception {
        File file = createTempFile(format);
        List<DurationData> expected = new ArrayList<>();
        for (Duration duration : SAMPLES) {
            expected.add(durationData(duration, duration.toString()));
        }
        expected.add(durationData(null, "null duration"));

        Assertions.assertEquals(expected, RoundTripHelper.writeAndRead(file, DurationData.class, expected));
        List<StringData> strings = RoundTripHelper.read(file, StringData.class);
        Assertions.assertEquals("PT1H30M", strings.get(1).getDuration());
    }

    @ParameterizedTest
    @ExcelFormatSource
    void readsIsoTextAndBlankCells(ExcelFormat format) throws Exception {
        File file = createTempFile(format);
        RoundTripHelper.write(
                file,
                StringData.class,
                Arrays.asList(
                        stringData("P1DT6H", "days"), stringData("pt-0.5s", "lowercase"), stringData("", "blank")));

        List<DurationData> rows = RoundTripHelper.read(file, DurationData.class);

        Assertions.assertEquals(3, rows.size());
        Assertions.assertEquals(Duration.ofHours(30), rows.get(0).getDuration());
        Assertions.assertEquals(Duration.ofMillis(-500), rows.get(1).getDuration());
        Assertions.assertNull(rows.get(2).getDuration());
    }

    @ParameterizedTest
    @ExcelFormatSource
    void reportsInvalidCellAsConversionFailure(ExcelFormat format) throws Exception {
        File file = createTempFile(format);
        RoundTripHelper.write(file, StringData.class, Collections.singletonList(stringData("1h30m", "invalid")));

        ExcelDataConvertException error = Assertions.assertThrows(
                ExcelDataConvertException.class, () -> RoundTripHelper.read(file, DurationData.class));
        Assertions.assertInstanceOf(DateTimeParseException.class, error.getCause());
    }

    @ParameterizedTest
    @ExcelFormatSource(FormatScope.BINARY)
    void readsNumericDayFractionsWithoutCustomRegistration(ExcelFormat format) throws Exception {
        File file = createTempFile(format);
        RoundTripHelper.write(file, DaysData.class, Arrays.asList(daysData(0.0625), daysData(1.5), daysData(-0.25)));

        List<DurationData> rows = RoundTripHelper.read(file, DurationData.class);

        Assertions.assertEquals(3, rows.size());
        Assertions.assertEquals(Duration.ofMinutes(90), rows.get(0).getDuration());
        Assertions.assertEquals(Duration.ofHours(36), rows.get(1).getDuration());
        Assertions.assertEquals(Duration.ofHours(-6), rows.get(2).getDuration());
    }

    @ParameterizedTest
    @ExcelFormatSource(FormatScope.BINARY)
    void numberConverterWritesFormattedDayFractions(ExcelFormat format) throws Exception {
        File file = createTempFile(format);
        List<NumberDurationData> data = new ArrayList<>();
        for (Duration duration : SAMPLES) {
            NumberDurationData row = new NumberDurationData();
            row.setDuration(duration);
            data.add(row);
        }

        List<NumberDurationData> result = RoundTripHelper.writeAndRead(file, NumberDurationData.class, data);

        Assertions.assertEquals(SAMPLES.size(), result.size());
        for (int i = 0; i < SAMPLES.size(); i++) {
            Duration expected = Duration.ofMillis(Math.round(SAMPLES.get(i).toNanos() / 1_000_000.0));
            Assertions.assertEquals(expected, result.get(i).getDuration(), "row " + i);
        }
        try (ExcelAssertions excel = ExcelAssertions.assertThat(file)) {
            excel.sheet(0)
                    .row(2)
                    .cell(0)
                    .hasNumericValue(0.0625)
                    .hasDataFormatString("[h]:mm:ss")
                    .and()
                    .and()
                    .row(4)
                    .cell(0)
                    .hasNumericValue(2.125);
        }
    }

    private static DurationData durationData(Duration duration, String label) {
        DurationData data = new DurationData();
        data.setDuration(duration);
        data.setLabel(label);
        return data;
    }

    private static StringData stringData(String duration, String label) {
        StringData data = new StringData();
        data.setDuration(duration);
        data.setLabel(label);
        return data;
    }

    private static DaysData daysData(double days) {
        DaysData data = new DaysData();
        data.setDuration(days);
        return data;
    }

    @Data
    public static class DurationData {
        private Duration duration;
        private String label;
    }

    @Data
    public static class StringData {
        private String duration;
        private String label;
    }

    @Data
    public static class DaysData {
        private Double duration;
    }

    @Data
    public static class NumberDurationData {
        @ExcelProperty(converter = DurationNumberConverter.class)
        @NumberFormat("[h]:mm:ss")
        private Duration duration;
    }
}
