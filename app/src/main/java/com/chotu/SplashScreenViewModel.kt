package com.chotu

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * ViewModel to control SplashScreen initialization.
 * Used with Android 12+ SplashScreen API to keep splash visible
 * while app initializes.
 */
@HiltViewModel
class SplashScreenViewModel @Inject constructor() : ViewModel() {

    private val _isInitializing = MutableStateFlow(true)
    val isInitializing: StateFlow<Boolean> = _isInitializing.asStateFlow()

    init {
        // Simulate initialization work - in production this would be
        // loading cached data, warming up engines, etc.
        viewModelScope.launch {
            delay(500) // Match splash screen duration
            _isInitializing.value = false
        }
    }
}
