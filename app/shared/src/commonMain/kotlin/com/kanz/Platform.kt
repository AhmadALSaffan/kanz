package com.kanz

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
