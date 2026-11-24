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
import org.apache.fesod.sheet.converters.Converter;
import org.apache.fesod.sheet.enums.CellDataTypeEnum;
import org.apache.fesod.sheet.metadata.GlobalConfiguration;
import org.apache.fesod.sheet.metadata.data.ReadCellData;
import org.apache.fesod.sheet.metadata.data.WriteCellData;
import org.apache.fesod.sheet.metadata.property.ExcelContentProperty;
import org.apache.fesod.sheet.util.DateUtils;
import org.apache.fesod.sheet.util.NumberUtils;

/**
 * Duration and number converter.
 * <p>
 * Uses Excel's native representation of a duration: a number of days, so that {@code 1.5} is 36 hours and
 * {@code 0.0625} is 1 hour 30 minutes. A cell formatted as {@code [h]:mm:ss}, e.g. through
 * {@link org.apache.fesod.sheet.annotation.format.NumberFormat}, displays the value as elapsed time and can be used in
 * formulas. The value is independent of the 1900/1904 date system.
 * <p>
 * Values are converted at millisecond precision, the practical precision of Excel. Reading rounds to the nearest
 * millisecond; writing rounds the duration to the nearest millisecond before dividing by the length of a day. Every
 * millisecond survives the double that xlsx and xls files store for durations of up to 1,000,000 days, positive or
 * negative.
 */
public class DurationNumberConverter implements Converter<Duration> {

    private static final BigDecimal MILLIS_PER_DAY = BigDecimal.valueOf(DateUtils.DAY_MILLISECONDS);

    @Override
    public Class<?> supportJavaTypeKey() {
        return Duration.class;
    }

    @Override
    public CellDataTypeEnum supportExcelTypeKey() {
        return CellDataTypeEnum.NUMBER;
    }

    @Override
    public Duration convertToJavaData(
            ReadCellData<?> cellData, ExcelContentProperty contentProperty, GlobalConfiguration globalConfiguration) {
        BigDecimal millis = cellData.getNumberValue().multiply(MILLIS_PER_DAY).setScale(0, RoundingMode.HALF_UP);
        return Duration.ofMillis(millis.longValueExact());
    }

    @Override
    public WriteCellData<?> convertToExcelData(
            Duration value, ExcelContentProperty contentProperty, GlobalConfiguration globalConfiguration) {
        // Duration#toMillis() rounds negative durations differently on JDK 8 and JDK 9+, so round explicitly.
        BigDecimal millis = BigDecimal.valueOf(value.getSeconds())
                .scaleByPowerOfTen(3)
                .add(BigDecimal.valueOf(value.getNano(), 6))
                .setScale(0, RoundingMode.HALF_UP);
        // 16 significant digits, about the precision of the double that Excel stores; more would be lost on write.
        BigDecimal days = millis.divide(MILLIS_PER_DAY, MathContext.DECIMAL64);
        return NumberUtils.formatToCellData(days, contentProperty);
    }
}
