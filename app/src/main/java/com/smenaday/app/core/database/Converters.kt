package com.smenaday.app.core.database

import androidx.room.TypeConverter
import com.smenaday.app.core.model.HourPrecision
import com.smenaday.app.core.model.NightBonusType
import com.smenaday.app.core.model.PayMethod
import com.smenaday.app.core.model.PayMode
import com.smenaday.app.core.model.ShiftCategory
import com.smenaday.app.core.model.TaxDisplayMode

class Converters {
    @TypeConverter
    fun fromShiftCategory(value: ShiftCategory): String = value.name

    @TypeConverter
    fun toShiftCategory(value: String): ShiftCategory = ShiftCategory.valueOf(value)

    @TypeConverter
    fun fromPayMethod(value: PayMethod): String = value.name

    @TypeConverter
    fun toPayMethod(value: String): PayMethod = PayMethod.valueOf(value)

    @TypeConverter
    fun fromPayMode(value: PayMode): String = value.name

    @TypeConverter
    fun toPayMode(value: String): PayMode = PayMode.valueOf(value)

    @TypeConverter
    fun fromNightBonusType(value: NightBonusType): String = value.name

    @TypeConverter
    fun toNightBonusType(value: String): NightBonusType = NightBonusType.valueOf(value)

    @TypeConverter
    fun fromHourPrecision(value: HourPrecision): String = value.name

    @TypeConverter
    fun toHourPrecision(value: String): HourPrecision = HourPrecision.valueOf(value)

    @TypeConverter
    fun fromTaxDisplayMode(value: TaxDisplayMode): String = value.name

    @TypeConverter
    fun toTaxDisplayMode(value: String): TaxDisplayMode = TaxDisplayMode.valueOf(value)
}
