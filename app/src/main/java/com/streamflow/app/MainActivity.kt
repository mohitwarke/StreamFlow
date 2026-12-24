package com.streamflow.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import com.streamflow.app.core.common.DeviceFormFactor
import com.streamflow.app.core.common.LocalDeviceFormFactor
import com.streamflow.app.core.common.detectDeviceFormFactor
import com.streamflow.app.ui.mobile.MobileAppRoot
import com.streamflow.app.ui.theme.StreamFlowTheme
import com.streamflow.app.ui.tv.TvAppRoot

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val formFactor = detectDeviceFormFactor(this)

        setContent {
            CompositionLocalProvider(LocalDeviceFormFactor provides formFactor) {
                StreamFlowTheme(formFactor = formFactor) {
                    when (formFactor) {
                        DeviceFormFactor.TV -> TvAppRoot()
                        DeviceFormFactor.MOBILE -> MobileAppRoot()
                    }
                }
            }
        }
    }
}
