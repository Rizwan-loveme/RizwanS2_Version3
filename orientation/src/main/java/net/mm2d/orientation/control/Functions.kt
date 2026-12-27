/*
 * Copyright (c) 2021 大前良介 (OHMAE Ryosuke)
 *
 * This software is released under the MIT License.
 * http://opensource.org/licenses/MIT
 */

package net.mm2d.orientation.control

import net.mm2d.android.orientationfaker.R
import net.mm2d.orientation.control.FunctionButton.LauncherButton
import net.mm2d.orientation.control.FunctionButton.OrientationButton

object Functions {
    interface Entity {
        val function: FunctionButton
        val icon: Int
        val label: Int
        val description: Int
    }

    data class OrientationEntity(
        override val function: OrientationButton,
        override val icon: Int,
        override val label: Int,
        override val description: Int,
    ) : Entity


    data class FunctionEntity(
        override val function: FunctionButton,
        override val icon: Int,
        override val label: Int,
        override val description: Int,
    ) : Entity

    val orientations: List<OrientationEntity> = listOf(
        OrientationEntity(
            OrientationButton.PORTRAIT,
            R.drawable.or_ic_portrait,
            R.string.or_label_portrait,
            R.string.or_description_portrait,
        ),
        OrientationEntity(
            OrientationButton.LANDSCAPE,
            R.drawable.or_ic_landscape,
            R.string.or_label_landscape,
            R.string.or_description_landscape,
        ),
        OrientationEntity(
            OrientationButton.REVERSE_PORTRAIT,
            R.drawable.or_ic_reverse_portrait,
            R.string.or_label_reverse_portrait,
            R.string.or_description_reverse_portrait,
        ),
        OrientationEntity(
            OrientationButton.REVERSE_LANDSCAPE,
            R.drawable.or_ic_reverse_landscape,
            R.string.or_label_reverse_landscape,
            R.string.or_description_reverse_landscape,
        ),
        OrientationEntity(
            OrientationButton.UNSPECIFIED,
            R.drawable.or_ic_unspecified,
            R.string.or_label_unspecified,
            R.string.or_description_unspecified,
        ),
        OrientationEntity(
            OrientationButton.FULL_SENSOR,
            R.drawable.or_ic_full_sensor,
            R.string.or_label_full_sensor,
            R.string.or_description_full_sensor,
        ),
        OrientationEntity(
            OrientationButton.SENSOR_PORTRAIT,
            R.drawable.or_ic_sensor_portrait,
            R.string.or_label_sensor_portrait,
            R.string.or_description_sensor_portrait,
        ),
        OrientationEntity(
            OrientationButton.SENSOR_LANDSCAPE,
            R.drawable.or_ic_sensor_landscape,
            R.string.or_label_sensor_landscape,
            R.string.or_description_sensor_landscape,
        ),
        OrientationEntity(
            OrientationButton.SENSOR_LIE_LEFT,
            R.drawable.or_ic_sensor_lie_left,
            R.string.or_label_sensor_lie_left,
            R.string.or_description_sensor_lie_left,
        ),
        OrientationEntity(
            OrientationButton.SENSOR_LIE_RIGHT,
            R.drawable.or_ic_sensor_lie_right,
            R.string.or_label_sensor_lie_right,
            R.string.or_description_sensor_lie_right,
        ),
        OrientationEntity(
            OrientationButton.SENSOR_HEADSTAND,
            R.drawable.or_ic_sensor_headstand,
            R.string.or_label_sensor_headstand,
            R.string.or_description_sensor_headstand,
        ),
        OrientationEntity(
            OrientationButton.SENSOR_FULL,
            R.drawable.or_ic_sensor_full,
            R.string.or_label_sensor_full,
            R.string.or_description_sensor_full,
        ),
        OrientationEntity(
            OrientationButton.SENSOR_FORWARD,
            R.drawable.or_ic_sensor_forward,
            R.string.or_label_sensor_forward,
            R.string.or_description_sensor_forward,
        ),
        OrientationEntity(
            OrientationButton.SENSOR_REVERSE,
            R.drawable.or_ic_sensor_reverse,
            R.string.or_label_sensor_reverse,
            R.string.or_description_sensor_reverse,
        ),
    )

    val functions: List<Entity> = orientations +
        FunctionEntity(
            LauncherButton.SETTINGS,
            R.drawable.or_ic_settings,
            R.string.or_label_setting,
            R.string.or_description_settings,
        )

    fun find(orientation: Orientation): Entity? = orientations.find { it.function.orientation == orientation }

    fun find(function: FunctionButton): Entity? = functions.find { it.function == function }
}
