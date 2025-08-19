package com.example.transapp.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.example.transapp.R

class SettingsActivity : AppCompatActivity() {
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "Cài đặt"
    }
    
    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
