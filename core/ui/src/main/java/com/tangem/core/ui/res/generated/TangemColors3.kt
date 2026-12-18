@file:Suppress("all")

package com.tangem.core.ui.res.generated

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/**
 * Auto-generated from design tokens. Do not edit manually.
 */
@Stable
class TangemColors3 internal constructor(
    val text: Text,
    val bg: Bg,
    val icon: Icon,
    val border: Border,
    val overlay: Overlay,
    val interaction: Interaction,
    val glow: Glow,
    val account: Account,
    val material: Material,
    val materialInverted: MaterialInverted,
    val materialModal: MaterialModal,
    val materialMenu: MaterialMenu,
) {

    @Stable
    class Text internal constructor(
        primary: Color,
        secondary: Color,
        tertiary: Color,
        brand: Color,
        val staticLight: StaticLight,
        val staticDark: StaticDark,
        val inverse: Inverse,
        val status: Status,
        val accent: Accent,
    ) {
        var primary by mutableStateOf(primary)
            private set
        var secondary by mutableStateOf(secondary)
            private set
        var tertiary by mutableStateOf(tertiary)
            private set
        var brand by mutableStateOf(brand)
            private set

        @Stable
        class StaticLight internal constructor(
            primary: Color,
            secondary: Color,
            tertiary: Color,
        ) {
            var primary by mutableStateOf(primary)
                private set
            var secondary by mutableStateOf(secondary)
                private set
            var tertiary by mutableStateOf(tertiary)
                private set

            fun update(other: StaticLight) {
                primary = other.primary
                secondary = other.secondary
                tertiary = other.tertiary
            }
        }

        @Stable
        class StaticDark internal constructor(
            primary: Color,
            secondary: Color,
            tertiary: Color,
        ) {
            var primary by mutableStateOf(primary)
                private set
            var secondary by mutableStateOf(secondary)
                private set
            var tertiary by mutableStateOf(tertiary)
                private set

            fun update(other: StaticDark) {
                primary = other.primary
                secondary = other.secondary
                tertiary = other.tertiary
            }
        }

        @Stable
        class Inverse internal constructor(
            primary: Color,
            secondary: Color,
            tertiary: Color,
        ) {
            var primary by mutableStateOf(primary)
                private set
            var secondary by mutableStateOf(secondary)
                private set
            var tertiary by mutableStateOf(tertiary)
                private set

            fun update(other: Inverse) {
                primary = other.primary
                secondary = other.secondary
                tertiary = other.tertiary
            }
        }

        @Stable
        class Status internal constructor(
            success: Color,
            error: Color,
            warning: Color,
            info: Color,
        ) {
            var success by mutableStateOf(success)
                private set
            var error by mutableStateOf(error)
                private set
            var warning by mutableStateOf(warning)
                private set
            var info by mutableStateOf(info)
                private set

            fun update(other: Status) {
                success = other.success
                error = other.error
                warning = other.warning
                info = other.info
            }
        }

        @Stable
        class Accent internal constructor(
            blue: Color,
            violet: Color,
            red: Color,
            orange: Color,
            yellow: Color,
            green: Color,
            neutral: Color,
        ) {
            var blue by mutableStateOf(blue)
                private set
            var violet by mutableStateOf(violet)
                private set
            var red by mutableStateOf(red)
                private set
            var orange by mutableStateOf(orange)
                private set
            var yellow by mutableStateOf(yellow)
                private set
            var green by mutableStateOf(green)
                private set
            var neutral by mutableStateOf(neutral)
                private set

            fun update(other: Accent) {
                blue = other.blue
                violet = other.violet
                red = other.red
                orange = other.orange
                yellow = other.yellow
                green = other.green
                neutral = other.neutral
            }
        }

        fun update(other: Text) {
            primary = other.primary
            secondary = other.secondary
            tertiary = other.tertiary
            brand = other.brand
            staticLight.update(other.staticLight)
            staticDark.update(other.staticDark)
            inverse.update(other.inverse)
            status.update(other.status)
            accent.update(other.accent)
        }
    }

    @Stable
    class Bg internal constructor(
        primary: Color,
        secondary: Color,
        tertiary: Color,
        brand: Color,
        inverse: Color,
        base: Color,
        disabled: Color,
        val transparent: Transparent,
        val status: Status,
        val accent: Accent,
        val special: Special,
    ) {
        var primary by mutableStateOf(primary)
            private set
        var secondary by mutableStateOf(secondary)
            private set
        var tertiary by mutableStateOf(tertiary)
            private set
        var brand by mutableStateOf(brand)
            private set
        var inverse by mutableStateOf(inverse)
            private set
        var base by mutableStateOf(base)
            private set
        var disabled by mutableStateOf(disabled)
            private set

        @Stable
        class Transparent internal constructor(
            primary: Color,
            secondary: Color,
            fullscreen: Color,
            val onMaterial: OnMaterial,
        ) {
            var primary by mutableStateOf(primary)
                private set
            var secondary by mutableStateOf(secondary)
                private set
            var fullscreen by mutableStateOf(fullscreen)
                private set

            @Stable
            class OnMaterial internal constructor(
                primary: Color,
                secondary: Color,
            ) {
                var primary by mutableStateOf(primary)
                    private set
                var secondary by mutableStateOf(secondary)
                    private set

                fun update(other: OnMaterial) {
                    primary = other.primary
                    secondary = other.secondary
                }
            }

            fun update(other: Transparent) {
                primary = other.primary
                secondary = other.secondary
                fullscreen = other.fullscreen
                onMaterial.update(other.onMaterial)
            }
        }

        @Stable
        class Status internal constructor(
            success: Color,
            successSubtle: Color,
            error: Color,
            errorSubtle: Color,
            warning: Color,
            warningSubtle: Color,
            info: Color,
            infoSubtle: Color,
        ) {
            var success by mutableStateOf(success)
                private set
            var successSubtle by mutableStateOf(successSubtle)
                private set
            var error by mutableStateOf(error)
                private set
            var errorSubtle by mutableStateOf(errorSubtle)
                private set
            var warning by mutableStateOf(warning)
                private set
            var warningSubtle by mutableStateOf(warningSubtle)
                private set
            var info by mutableStateOf(info)
                private set
            var infoSubtle by mutableStateOf(infoSubtle)
                private set

            fun update(other: Status) {
                success = other.success
                successSubtle = other.successSubtle
                error = other.error
                errorSubtle = other.errorSubtle
                warning = other.warning
                warningSubtle = other.warningSubtle
                info = other.info
                infoSubtle = other.infoSubtle
            }
        }

        @Stable
        class Accent internal constructor(
            blue: Color,
            blueSubtle: Color,
            violet: Color,
            violetSubtle: Color,
            red: Color,
            redSubtle: Color,
            orange: Color,
            orangeSubtle: Color,
            yellow: Color,
            yellowSubtle: Color,
            green: Color,
            greenSubtle: Color,
            neutral: Color,
            neutralSubtle: Color,
        ) {
            var blue by mutableStateOf(blue)
                private set
            var blueSubtle by mutableStateOf(blueSubtle)
                private set
            var violet by mutableStateOf(violet)
                private set
            var violetSubtle by mutableStateOf(violetSubtle)
                private set
            var red by mutableStateOf(red)
                private set
            var redSubtle by mutableStateOf(redSubtle)
                private set
            var orange by mutableStateOf(orange)
                private set
            var orangeSubtle by mutableStateOf(orangeSubtle)
                private set
            var yellow by mutableStateOf(yellow)
                private set
            var yellowSubtle by mutableStateOf(yellowSubtle)
                private set
            var green by mutableStateOf(green)
                private set
            var greenSubtle by mutableStateOf(greenSubtle)
                private set
            var neutral by mutableStateOf(neutral)
                private set
            var neutralSubtle by mutableStateOf(neutralSubtle)
                private set

            fun update(other: Accent) {
                blue = other.blue
                blueSubtle = other.blueSubtle
                violet = other.violet
                violetSubtle = other.violetSubtle
                red = other.red
                redSubtle = other.redSubtle
                orange = other.orange
                orangeSubtle = other.orangeSubtle
                yellow = other.yellow
                yellowSubtle = other.yellowSubtle
                green = other.green
                greenSubtle = other.greenSubtle
                neutral = other.neutral
                neutralSubtle = other.neutralSubtle
            }
        }

        @Stable
        class Special internal constructor(
            control: Color,
            switch: Color,
        ) {
            var control by mutableStateOf(control)
                private set
            var switch by mutableStateOf(switch)
                private set

            fun update(other: Special) {
                control = other.control
                switch = other.switch
            }
        }

        fun update(other: Bg) {
            primary = other.primary
            secondary = other.secondary
            tertiary = other.tertiary
            brand = other.brand
            inverse = other.inverse
            base = other.base
            disabled = other.disabled
            transparent.update(other.transparent)
            status.update(other.status)
            accent.update(other.accent)
            special.update(other.special)
        }
    }

    @Stable
    class Icon internal constructor(
        primary: Color,
        secondary: Color,
        tertiary: Color,
        brand: Color,
        val staticLight: StaticLight,
        val staticDark: StaticDark,
        val inverse: Inverse,
        val status: Status,
        val accent: Accent,
    ) {
        var primary by mutableStateOf(primary)
            private set
        var secondary by mutableStateOf(secondary)
            private set
        var tertiary by mutableStateOf(tertiary)
            private set
        var brand by mutableStateOf(brand)
            private set

        @Stable
        class StaticLight internal constructor(
            primary: Color,
            secondary: Color,
            tertiary: Color,
        ) {
            var primary by mutableStateOf(primary)
                private set
            var secondary by mutableStateOf(secondary)
                private set
            var tertiary by mutableStateOf(tertiary)
                private set

            fun update(other: StaticLight) {
                primary = other.primary
                secondary = other.secondary
                tertiary = other.tertiary
            }
        }

        @Stable
        class StaticDark internal constructor(
            primary: Color,
            secondary: Color,
            tertiary: Color,
        ) {
            var primary by mutableStateOf(primary)
                private set
            var secondary by mutableStateOf(secondary)
                private set
            var tertiary by mutableStateOf(tertiary)
                private set

            fun update(other: StaticDark) {
                primary = other.primary
                secondary = other.secondary
                tertiary = other.tertiary
            }
        }

        @Stable
        class Inverse internal constructor(
            primary: Color,
            secondary: Color,
            tertiary: Color,
        ) {
            var primary by mutableStateOf(primary)
                private set
            var secondary by mutableStateOf(secondary)
                private set
            var tertiary by mutableStateOf(tertiary)
                private set

            fun update(other: Inverse) {
                primary = other.primary
                secondary = other.secondary
                tertiary = other.tertiary
            }
        }

        @Stable
        class Status internal constructor(
            success: Color,
            error: Color,
            warning: Color,
            info: Color,
        ) {
            var success by mutableStateOf(success)
                private set
            var error by mutableStateOf(error)
                private set
            var warning by mutableStateOf(warning)
                private set
            var info by mutableStateOf(info)
                private set

            fun update(other: Status) {
                success = other.success
                error = other.error
                warning = other.warning
                info = other.info
            }
        }

        @Stable
        class Accent internal constructor(
            blue: Color,
            violet: Color,
            red: Color,
            orange: Color,
            yellow: Color,
            green: Color,
            neutral: Color,
        ) {
            var blue by mutableStateOf(blue)
                private set
            var violet by mutableStateOf(violet)
                private set
            var red by mutableStateOf(red)
                private set
            var orange by mutableStateOf(orange)
                private set
            var yellow by mutableStateOf(yellow)
                private set
            var green by mutableStateOf(green)
                private set
            var neutral by mutableStateOf(neutral)
                private set

            fun update(other: Accent) {
                blue = other.blue
                violet = other.violet
                red = other.red
                orange = other.orange
                yellow = other.yellow
                green = other.green
                neutral = other.neutral
            }
        }

        fun update(other: Icon) {
            primary = other.primary
            secondary = other.secondary
            tertiary = other.tertiary
            brand = other.brand
            staticLight.update(other.staticLight)
            staticDark.update(other.staticDark)
            inverse.update(other.inverse)
            status.update(other.status)
            accent.update(other.accent)
        }
    }

    @Stable
    class Border internal constructor(
        primary: Color,
        secondary: Color,
        tertiary: Color,
        brand: Color,
        val inverse: Inverse,
        val status: Status,
        val accent: Accent,
    ) {
        var primary by mutableStateOf(primary)
            private set
        var secondary by mutableStateOf(secondary)
            private set
        var tertiary by mutableStateOf(tertiary)
            private set
        var brand by mutableStateOf(brand)
            private set

        @Stable
        class Inverse internal constructor(
            primary: Color,
            secondary: Color,
            tertiary: Color,
        ) {
            var primary by mutableStateOf(primary)
                private set
            var secondary by mutableStateOf(secondary)
                private set
            var tertiary by mutableStateOf(tertiary)
                private set

            fun update(other: Inverse) {
                primary = other.primary
                secondary = other.secondary
                tertiary = other.tertiary
            }
        }

        @Stable
        class Status internal constructor(
            success: Color,
            successSubtle: Color,
            error: Color,
            errorSubtle: Color,
            warning: Color,
            warningSubtle: Color,
            info: Color,
            infoSubtle: Color,
        ) {
            var success by mutableStateOf(success)
                private set
            var successSubtle by mutableStateOf(successSubtle)
                private set
            var error by mutableStateOf(error)
                private set
            var errorSubtle by mutableStateOf(errorSubtle)
                private set
            var warning by mutableStateOf(warning)
                private set
            var warningSubtle by mutableStateOf(warningSubtle)
                private set
            var info by mutableStateOf(info)
                private set
            var infoSubtle by mutableStateOf(infoSubtle)
                private set

            fun update(other: Status) {
                success = other.success
                successSubtle = other.successSubtle
                error = other.error
                errorSubtle = other.errorSubtle
                warning = other.warning
                warningSubtle = other.warningSubtle
                info = other.info
                infoSubtle = other.infoSubtle
            }
        }

        @Stable
        class Accent internal constructor(
            blue: Color,
            blueSubtle: Color,
            violet: Color,
            violetSubtle: Color,
            red: Color,
            redSubtle: Color,
            orange: Color,
            orangeSubtle: Color,
            yellow: Color,
            yellowSubtle: Color,
            green: Color,
            greenSubtle: Color,
            neutral: Color,
            neutralSubtle: Color,
        ) {
            var blue by mutableStateOf(blue)
                private set
            var blueSubtle by mutableStateOf(blueSubtle)
                private set
            var violet by mutableStateOf(violet)
                private set
            var violetSubtle by mutableStateOf(violetSubtle)
                private set
            var red by mutableStateOf(red)
                private set
            var redSubtle by mutableStateOf(redSubtle)
                private set
            var orange by mutableStateOf(orange)
                private set
            var orangeSubtle by mutableStateOf(orangeSubtle)
                private set
            var yellow by mutableStateOf(yellow)
                private set
            var yellowSubtle by mutableStateOf(yellowSubtle)
                private set
            var green by mutableStateOf(green)
                private set
            var greenSubtle by mutableStateOf(greenSubtle)
                private set
            var neutral by mutableStateOf(neutral)
                private set
            var neutralSubtle by mutableStateOf(neutralSubtle)
                private set

            fun update(other: Accent) {
                blue = other.blue
                blueSubtle = other.blueSubtle
                violet = other.violet
                violetSubtle = other.violetSubtle
                red = other.red
                redSubtle = other.redSubtle
                orange = other.orange
                orangeSubtle = other.orangeSubtle
                yellow = other.yellow
                yellowSubtle = other.yellowSubtle
                green = other.green
                greenSubtle = other.greenSubtle
                neutral = other.neutral
                neutralSubtle = other.neutralSubtle
            }
        }

        fun update(other: Border) {
            primary = other.primary
            secondary = other.secondary
            tertiary = other.tertiary
            brand = other.brand
            inverse.update(other.inverse)
            status.update(other.status)
            accent.update(other.accent)
        }
    }

    @Stable
    class Overlay internal constructor(
        modal: Color,
    ) {
        var modal by mutableStateOf(modal)
            private set

        fun update(other: Overlay) {
            modal = other.modal
        }
    }

    @Stable
    class Interaction internal constructor(
        val press: Press,
        val focusRing: FocusRing,
    ) {

        @Stable
        class Press internal constructor(
            default: Color,
            light: Color,
            staticLight: Color,
            staticDark: Color,
            inverse: Color,
        ) {
            var default by mutableStateOf(default)
                private set
            var light by mutableStateOf(light)
                private set
            var staticLight by mutableStateOf(staticLight)
                private set
            var staticDark by mutableStateOf(staticDark)
                private set
            var inverse by mutableStateOf(inverse)
                private set

            fun update(other: Press) {
                default = other.default
                light = other.light
                staticLight = other.staticLight
                staticDark = other.staticDark
                inverse = other.inverse
            }
        }

        @Stable
        class FocusRing internal constructor(
            default: Color,
            brand: Color,
        ) {
            var default by mutableStateOf(default)
                private set
            var brand by mutableStateOf(brand)
                private set

            fun update(other: FocusRing) {
                default = other.default
                brand = other.brand
            }
        }

        fun update(other: Interaction) {
            press.update(other.press)
            focusRing.update(other.focusRing)
        }
    }

    @Stable
    class Glow internal constructor(
        val magic: Magic,
        val magicBlend: MagicBlend,
        val success: Success,
        val error: Error,
        val warning: Warning,
        val info: Info,
    ) {

        @Stable
        class Magic internal constructor(
            step1: Color,
            step2: Color,
            step3: Color,
            step4: Color,
            step5: Color,
            step6: Color,
            step7: Color,
            step8: Color,
            step9: Color,
            step10: Color,
        ) {
            var step1 by mutableStateOf(step1)
                private set
            var step2 by mutableStateOf(step2)
                private set
            var step3 by mutableStateOf(step3)
                private set
            var step4 by mutableStateOf(step4)
                private set
            var step5 by mutableStateOf(step5)
                private set
            var step6 by mutableStateOf(step6)
                private set
            var step7 by mutableStateOf(step7)
                private set
            var step8 by mutableStateOf(step8)
                private set
            var step9 by mutableStateOf(step9)
                private set
            var step10 by mutableStateOf(step10)
                private set

            fun update(other: Magic) {
                step1 = other.step1
                step2 = other.step2
                step3 = other.step3
                step4 = other.step4
                step5 = other.step5
                step6 = other.step6
                step7 = other.step7
                step8 = other.step8
                step9 = other.step9
                step10 = other.step10
            }
        }

        @Stable
        class MagicBlend internal constructor(
            step1: Color,
            step2: Color,
            step3: Color,
            step4: Color,
            step5: Color,
            step6: Color,
            step7: Color,
            step8: Color,
            step9: Color,
            step10: Color,
        ) {
            var step1 by mutableStateOf(step1)
                private set
            var step2 by mutableStateOf(step2)
                private set
            var step3 by mutableStateOf(step3)
                private set
            var step4 by mutableStateOf(step4)
                private set
            var step5 by mutableStateOf(step5)
                private set
            var step6 by mutableStateOf(step6)
                private set
            var step7 by mutableStateOf(step7)
                private set
            var step8 by mutableStateOf(step8)
                private set
            var step9 by mutableStateOf(step9)
                private set
            var step10 by mutableStateOf(step10)
                private set

            fun update(other: MagicBlend) {
                step1 = other.step1
                step2 = other.step2
                step3 = other.step3
                step4 = other.step4
                step5 = other.step5
                step6 = other.step6
                step7 = other.step7
                step8 = other.step8
                step9 = other.step9
                step10 = other.step10
            }
        }

        @Stable
        class Success internal constructor(
            step1: Color,
            step2: Color,
            step3: Color,
            step4: Color,
            step5: Color,
            step6: Color,
            step7: Color,
            step8: Color,
            step9: Color,
            step10: Color,
        ) {
            var step1 by mutableStateOf(step1)
                private set
            var step2 by mutableStateOf(step2)
                private set
            var step3 by mutableStateOf(step3)
                private set
            var step4 by mutableStateOf(step4)
                private set
            var step5 by mutableStateOf(step5)
                private set
            var step6 by mutableStateOf(step6)
                private set
            var step7 by mutableStateOf(step7)
                private set
            var step8 by mutableStateOf(step8)
                private set
            var step9 by mutableStateOf(step9)
                private set
            var step10 by mutableStateOf(step10)
                private set

            fun update(other: Success) {
                step1 = other.step1
                step2 = other.step2
                step3 = other.step3
                step4 = other.step4
                step5 = other.step5
                step6 = other.step6
                step7 = other.step7
                step8 = other.step8
                step9 = other.step9
                step10 = other.step10
            }
        }

        @Stable
        class Error internal constructor(
            step1: Color,
            step2: Color,
            step3: Color,
            step4: Color,
            step5: Color,
            step6: Color,
            step7: Color,
            step8: Color,
            step9: Color,
            step10: Color,
        ) {
            var step1 by mutableStateOf(step1)
                private set
            var step2 by mutableStateOf(step2)
                private set
            var step3 by mutableStateOf(step3)
                private set
            var step4 by mutableStateOf(step4)
                private set
            var step5 by mutableStateOf(step5)
                private set
            var step6 by mutableStateOf(step6)
                private set
            var step7 by mutableStateOf(step7)
                private set
            var step8 by mutableStateOf(step8)
                private set
            var step9 by mutableStateOf(step9)
                private set
            var step10 by mutableStateOf(step10)
                private set

            fun update(other: Error) {
                step1 = other.step1
                step2 = other.step2
                step3 = other.step3
                step4 = other.step4
                step5 = other.step5
                step6 = other.step6
                step7 = other.step7
                step8 = other.step8
                step9 = other.step9
                step10 = other.step10
            }
        }

        @Stable
        class Warning internal constructor(
            step1: Color,
            step2: Color,
            step3: Color,
            step4: Color,
            step5: Color,
            step6: Color,
            step7: Color,
            step8: Color,
            step9: Color,
            step10: Color,
        ) {
            var step1 by mutableStateOf(step1)
                private set
            var step2 by mutableStateOf(step2)
                private set
            var step3 by mutableStateOf(step3)
                private set
            var step4 by mutableStateOf(step4)
                private set
            var step5 by mutableStateOf(step5)
                private set
            var step6 by mutableStateOf(step6)
                private set
            var step7 by mutableStateOf(step7)
                private set
            var step8 by mutableStateOf(step8)
                private set
            var step9 by mutableStateOf(step9)
                private set
            var step10 by mutableStateOf(step10)
                private set

            fun update(other: Warning) {
                step1 = other.step1
                step2 = other.step2
                step3 = other.step3
                step4 = other.step4
                step5 = other.step5
                step6 = other.step6
                step7 = other.step7
                step8 = other.step8
                step9 = other.step9
                step10 = other.step10
            }
        }

        @Stable
        class Info internal constructor(
            step1: Color,
            step2: Color,
            step3: Color,
            step4: Color,
            step5: Color,
            step6: Color,
            step7: Color,
            step8: Color,
            step9: Color,
            step10: Color,
        ) {
            var step1 by mutableStateOf(step1)
                private set
            var step2 by mutableStateOf(step2)
                private set
            var step3 by mutableStateOf(step3)
                private set
            var step4 by mutableStateOf(step4)
                private set
            var step5 by mutableStateOf(step5)
                private set
            var step6 by mutableStateOf(step6)
                private set
            var step7 by mutableStateOf(step7)
                private set
            var step8 by mutableStateOf(step8)
                private set
            var step9 by mutableStateOf(step9)
                private set
            var step10 by mutableStateOf(step10)
                private set

            fun update(other: Info) {
                step1 = other.step1
                step2 = other.step2
                step3 = other.step3
                step4 = other.step4
                step5 = other.step5
                step6 = other.step6
                step7 = other.step7
                step8 = other.step8
                step9 = other.step9
                step10 = other.step10
            }
        }

        fun update(other: Glow) {
            magic.update(other.magic)
            magicBlend.update(other.magicBlend)
            success.update(other.success)
            error.update(other.error)
            warning.update(other.warning)
            info.update(other.info)
        }
    }

    @Stable
    class Account internal constructor(
        vitalGreen: Color,
        ufoGreen: Color,
        caribbeanBlue: Color,
        azureBlue: Color,
        palatinateBlue: Color,
        candyGrapeFizz: Color,
        dullLavender: Color,
        fuchsiaNebula: Color,
        sweetDesire: Color,
        mexicanPink: Color,
        pelati: Color,
        pattypan: Color,
        visa: Color,
    ) {
        var vitalGreen by mutableStateOf(vitalGreen)
            private set
        var ufoGreen by mutableStateOf(ufoGreen)
            private set
        var caribbeanBlue by mutableStateOf(caribbeanBlue)
            private set
        var azureBlue by mutableStateOf(azureBlue)
            private set
        var palatinateBlue by mutableStateOf(palatinateBlue)
            private set
        var candyGrapeFizz by mutableStateOf(candyGrapeFizz)
            private set
        var dullLavender by mutableStateOf(dullLavender)
            private set
        var fuchsiaNebula by mutableStateOf(fuchsiaNebula)
            private set
        var sweetDesire by mutableStateOf(sweetDesire)
            private set
        var mexicanPink by mutableStateOf(mexicanPink)
            private set
        var pelati by mutableStateOf(pelati)
            private set
        var pattypan by mutableStateOf(pattypan)
            private set
        var visa by mutableStateOf(visa)
            private set

        fun update(other: Account) {
            vitalGreen = other.vitalGreen
            ufoGreen = other.ufoGreen
            caribbeanBlue = other.caribbeanBlue
            azureBlue = other.azureBlue
            palatinateBlue = other.palatinateBlue
            candyGrapeFizz = other.candyGrapeFizz
            dullLavender = other.dullLavender
            fuchsiaNebula = other.fuchsiaNebula
            sweetDesire = other.sweetDesire
            mexicanPink = other.mexicanPink
            pelati = other.pelati
            pattypan = other.pattypan
            visa = other.visa
        }
    }

    @Stable
    class Material internal constructor(
        val tint: Tint,
        val fill: Fill,
        val border: Border,
    ) {

        @Stable
        class Tint internal constructor(
            glass: Color,
            blur: Color,
            solid: Color,
        ) {
            var glass by mutableStateOf(glass)
                private set
            var blur by mutableStateOf(blur)
                private set
            var solid by mutableStateOf(solid)
                private set

            fun update(other: Tint) {
                glass = other.glass
                blur = other.blur
                solid = other.solid
            }
        }

        @Stable
        class Fill internal constructor(
            glass: Color,
            blur: Color,
            solid: Color,
        ) {
            var glass by mutableStateOf(glass)
                private set
            var blur by mutableStateOf(blur)
                private set
            var solid by mutableStateOf(solid)
                private set

            fun update(other: Fill) {
                glass = other.glass
                blur = other.blur
                solid = other.solid
            }
        }

        @Stable
        class Border internal constructor(
            start: Color,
            mid: Color,
            end: Color,
        ) {
            var start by mutableStateOf(start)
                private set
            var mid by mutableStateOf(mid)
                private set
            var end by mutableStateOf(end)
                private set

            fun update(other: Border) {
                start = other.start
                mid = other.mid
                end = other.end
            }
        }

        fun update(other: Material) {
            tint.update(other.tint)
            fill.update(other.fill)
            border.update(other.border)
        }
    }

    @Stable
    class MaterialInverted internal constructor(
        val tint: Tint,
        val fill: Fill,
        val border: Border,
    ) {

        @Stable
        class Tint internal constructor(
            glass: Color,
            blur: Color,
            solid: Color,
        ) {
            var glass by mutableStateOf(glass)
                private set
            var blur by mutableStateOf(blur)
                private set
            var solid by mutableStateOf(solid)
                private set

            fun update(other: Tint) {
                glass = other.glass
                blur = other.blur
                solid = other.solid
            }
        }

        @Stable
        class Fill internal constructor(
            glass: Color,
            blur: Color,
            solid: Color,
        ) {
            var glass by mutableStateOf(glass)
                private set
            var blur by mutableStateOf(blur)
                private set
            var solid by mutableStateOf(solid)
                private set

            fun update(other: Fill) {
                glass = other.glass
                blur = other.blur
                solid = other.solid
            }
        }

        @Stable
        class Border internal constructor(
            start: Color,
            mid: Color,
            end: Color,
        ) {
            var start by mutableStateOf(start)
                private set
            var mid by mutableStateOf(mid)
                private set
            var end by mutableStateOf(end)
                private set

            fun update(other: Border) {
                start = other.start
                mid = other.mid
                end = other.end
            }
        }

        fun update(other: MaterialInverted) {
            tint.update(other.tint)
            fill.update(other.fill)
            border.update(other.border)
        }
    }

    @Stable
    class MaterialModal internal constructor(
        val tint: Tint,
        val fill: Fill,
        val border: Border,
    ) {

        @Stable
        class Tint internal constructor(
            glass: Color,
            blur: Color,
            solid: Color,
        ) {
            var glass by mutableStateOf(glass)
                private set
            var blur by mutableStateOf(blur)
                private set
            var solid by mutableStateOf(solid)
                private set

            fun update(other: Tint) {
                glass = other.glass
                blur = other.blur
                solid = other.solid
            }
        }

        @Stable
        class Fill internal constructor(
            glass: Color,
            blur: Color,
            solid: Color,
        ) {
            var glass by mutableStateOf(glass)
                private set
            var blur by mutableStateOf(blur)
                private set
            var solid by mutableStateOf(solid)
                private set

            fun update(other: Fill) {
                glass = other.glass
                blur = other.blur
                solid = other.solid
            }
        }

        @Stable
        class Border internal constructor(
            start: Color,
            mid: Color,
            end: Color,
        ) {
            var start by mutableStateOf(start)
                private set
            var mid by mutableStateOf(mid)
                private set
            var end by mutableStateOf(end)
                private set

            fun update(other: Border) {
                start = other.start
                mid = other.mid
                end = other.end
            }
        }

        fun update(other: MaterialModal) {
            tint.update(other.tint)
            fill.update(other.fill)
            border.update(other.border)
        }
    }

    @Stable
    class MaterialMenu internal constructor(
        val tint: Tint,
        val fill: Fill,
        val border: Border,
    ) {

        @Stable
        class Tint internal constructor(
            glass: Color,
            blur: Color,
            solid: Color,
        ) {
            var glass by mutableStateOf(glass)
                private set
            var blur by mutableStateOf(blur)
                private set
            var solid by mutableStateOf(solid)
                private set

            fun update(other: Tint) {
                glass = other.glass
                blur = other.blur
                solid = other.solid
            }
        }

        @Stable
        class Fill internal constructor(
            glass: Color,
            blur: Color,
            solid: Color,
        ) {
            var glass by mutableStateOf(glass)
                private set
            var blur by mutableStateOf(blur)
                private set
            var solid by mutableStateOf(solid)
                private set

            fun update(other: Fill) {
                glass = other.glass
                blur = other.blur
                solid = other.solid
            }
        }

        @Stable
        class Border internal constructor(
            start: Color,
            mid: Color,
            end: Color,
        ) {
            var start by mutableStateOf(start)
                private set
            var mid by mutableStateOf(mid)
                private set
            var end by mutableStateOf(end)
                private set

            fun update(other: Border) {
                start = other.start
                mid = other.mid
                end = other.end
            }
        }

        fun update(other: MaterialMenu) {
            tint.update(other.tint)
            fill.update(other.fill)
            border.update(other.border)
        }
    }

    fun update(other: TangemColors3) {
        text.update(other.text)
        bg.update(other.bg)
        icon.update(other.icon)
        border.update(other.border)
        overlay.update(other.overlay)
        interaction.update(other.interaction)
        glow.update(other.glow)
        account.update(other.account)
        material.update(other.material)
        materialInverted.update(other.materialInverted)
        materialModal.update(other.materialModal)
        materialMenu.update(other.materialMenu)
    }
}