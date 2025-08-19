package com.example.transapp.utils

import android.content.Context
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object UIUtils {
    
    fun showToast(context: Context, message: String, duration: Int = Toast.LENGTH_SHORT) {
        Toast.makeText(context, message, duration).show()
    }
    
    fun runOnUIThread(scope: CoroutineScope, action: () -> Unit) {
        scope.launch(Dispatchers.Main) {
            action()
        }
    }
    
    fun runOnBackground(scope: CoroutineScope, action: suspend () -> Unit) {
        scope.launch(Dispatchers.IO) {
            action()
        }
    }
}
