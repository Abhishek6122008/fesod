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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.apache.fesod.common.util.StringUtils;
import org.apache.fesod.sheet.converters.Converter;
import org.apache.fesod.sheet.enums.CellDataTypeEnum;
import org.apache.fesod.sheet.metadata.GlobalConfiguration;
import org.apache.fesod.sheet.metadata.data.ReadCellData;
import org.apache.fesod.sheet.metadata.data.WriteCellData;
import org.apache.fesod.sheet.metadata.property.ExcelContentProperty;

/**
 * Duration and string converter.
 * <p>
 * Writes the ISO-8601 representation from {@link Duration#toString()}, e.g. {@code PT1H30M}, and reads it back with
 * {@link Duration#parse(CharSequence)}. Blank strings are treated as missing values, like blank cells. Leading and
 * trailing whitespace is trimmed before parsing.
 */
public class DurationStringConverter implements Converter<Duration> {

    /**
     * JDK 8 parses a negative seconds field whose integer part is zero, e.g. {@code PT-0.5S}, as positive
     * (JDK-8054978, fixed in JDK 9). Detected once so that the correction is a no-op on fixed runtimes.
     */
    private static final boolean PARSE_DROPS_NEGATIVE_ZERO_SECONDS_SIGN =
            !Duration.parse("PT-0.5S").isNegative();

    /**
     * The seconds field of an ISO-8601 duration with a negative zero integer part and a fraction, e.g. the
     * {@code -0.5S} in {@code PT1M-0.5S}.
     */
    private static final Pattern NEGATIVE_ZERO_SECONDS = Pattern.compile("(?<=[TtHhMm])-0+[.,]([0-9]{1,9})[Ss]$");

    @Override
    public Class<?> supportJavaTypeKey() {
        return Duration.class;
    }

    @Override
    public CellDataTypeEnum supportExcelTypeKey() {
        return CellDataTypeEnum.STRING;
    }

    @Override
    public Duration convertToJavaData(
            ReadCellData<?> cellData, ExcelContentProperty contentProperty, GlobalConfiguration globalConfiguration) {
        String value = cellData.getStringValue();
        if (StringUtils.isBlank(value)) {
            return null;
        }
        String text = value.trim();
        Duration duration = Duration.parse(text);
        if (PARSE_DROPS_NEGATIVE_ZERO_SECONDS_SIGN) {
            duration = restoreNegativeZeroSecondsSign(text, duration);
        }
        return duration;
    }

    @Override
    public WriteCellData<?> convertToExcelData(
            Duration value, ExcelContentProperty contentProperty, GlobalConfiguration globalConfiguration) {
        return new WriteCellData<>(value.toString());
    }

    /**
     * Corrects a duration that a JDK 8 runtime parsed from {@code text} with the sign of a negative zero seconds
     * fraction dropped. JDK 8 adds the fraction where it should subtract it, before applying the leading sign of the
     * whole duration.
     *
     * @param text the ISO-8601 text that was parsed
     * @param parsed the result of {@link Duration#parse(CharSequence)} on a runtime affected by JDK-8054978
     * @return the duration that {@code text} actually represents
     */
    static Duration restoreNegativeZeroSecondsSign(String text, Duration parsed) {
        Matcher matcher = NEGATIVE_ZERO_SECONDS.matcher(text);
        if (!matcher.find()) {
            return parsed;
        }
        long fractionNanos = Long.parseLong((matcher.group(1) + "000000000").substring(0, 9));
        Duration correction = Duration.ofNanos(fractionNanos).multipliedBy(2);
        return text.charAt(0) == '-' ? parsed.plus(correction) : parsed.minus(correction);
    }
}
