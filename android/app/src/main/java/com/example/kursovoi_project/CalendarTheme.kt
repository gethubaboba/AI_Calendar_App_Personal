package com.example.kursovoi_project

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightPalette=lightColorScheme(
    primary=Color(0xff12825b),onPrimary=Color.White,
    secondary=Color(0xff12825b),onSecondary=Color.White,tertiary=Color(0xff12825b),
    background=Color(0xfff5f8f7),onBackground=Color(0xff152a22),
    surface=Color.White,onSurface=Color(0xff152a22),surfaceVariant=Color(0xffedf3ef),
    onSurfaceVariant=Color(0xff687b72),outline=Color(0xffa4b9ac),
    secondaryContainer=Color(0xffddf5e8),onSecondaryContainer=Color(0xff14583e))
private val DarkPalette=darkColorScheme(
    primary=Color(0xff75dcac),onPrimary=Color(0xff103525),
    secondary=Color(0xff75dcac),onSecondary=Color(0xff103525),tertiary=Color(0xff75dcac),
    background=Color(0xff101916),onBackground=Color(0xffeaf3ed),
    surface=Color(0xff1a2822),onSurface=Color(0xffeaf3ed),surfaceVariant=Color(0xff26372e),
    onSurfaceVariant=Color(0xffa4b9ac),outline=Color(0xff647e6e),
    secondaryContainer=Color(0xff223c30),onSecondaryContainer=Color(0xffa4f0c7))
val palette: ColorScheme @Composable get()=MaterialTheme.colorScheme
val Emerald: Color @Composable get()=palette.primary
val Ink: Color @Composable get()=palette.onSurface
val Muted: Color @Composable get()=palette.onSurfaceVariant
val Mint: Color @Composable get()=palette.secondaryContainer

@Composable fun CalendarTheme(mode:String, content:@Composable ()->Unit) {
    val dark=mode=="dark" || mode=="system" && isSystemInDarkTheme()
    MaterialTheme(colorScheme=if(dark)DarkPalette else LightPalette,content=content)
}
