package com.example.busapp

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager

class BusAppApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                val isLightAuthScreen = activity is com.example.busapp.ui.auth.SplashActivity ||
                    activity is com.example.busapp.ui.auth.LoginActivity ||
                    activity is com.example.busapp.ui.auth.RegisterActivity

                WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
                    isAppearanceLightStatusBars = isLightAuthScreen
                }

                if (activity is FragmentActivity) {
                    activity.supportFragmentManager.registerFragmentLifecycleCallbacks(
                        object : FragmentManager.FragmentLifecycleCallbacks() {
                            override fun onFragmentViewCreated(
                                fm: FragmentManager,
                                f: Fragment,
                                v: View,
                                savedInstanceState: Bundle?
                            ) {
                                applyHeaderInsetsRecursively(v)
                            }
                        },
                        true
                    )
                }
            }

            override fun onActivityStarted(activity: Activity) {
                applyHeaderInsetsRecursively(activity.window.decorView)
            }

            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    private fun applyHeaderInsetsRecursively(view: View) {
        if (view.tag == HEADER_TAG) {
            installStatusBarInsetPadding(view)
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                applyHeaderInsetsRecursively(view.getChildAt(i))
            }
        }
    }

    private fun installStatusBarInsetPadding(headerView: View) {
        if (headerView.getTag(R.id.tag_header_insets_applied) == true) {
            ViewCompat.requestApplyInsets(headerView)
            return
        }
        headerView.setTag(R.id.tag_header_insets_applied, true)
        val initialTop = headerView.paddingTop

        ViewCompat.setOnApplyWindowInsetsListener(headerView) { v, insets ->
            val topInset = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
            ).top
            v.setPadding(v.paddingLeft, initialTop + topInset, v.paddingRight, v.paddingBottom)
            insets
        }

        val rootInsets = ViewCompat.getRootWindowInsets(headerView)
        if (rootInsets != null) {
            val topInset = rootInsets.getInsets(
                WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.displayCutout()
            ).top
            headerView.setPadding(
                headerView.paddingLeft,
                initialTop + topInset,
                headerView.paddingRight,
                headerView.paddingBottom
            )
        } else {
            ViewCompat.requestApplyInsets(headerView)
        }
    }

    companion object {
        const val HEADER_TAG = "status_bar_header"
    }
}
