package com.erivobd.tathyastudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val AppBackground = Color(0xFF090B10)
private val SurfaceColor = Color(0xFF141923)
private val AccentBlue = Color(0xFF5B8CFF)
private val MutedText = Color(0xFF929BAA)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TathyaStudioTheme {
                DashboardScreen()
            }
        }
    }
}

@Composable
private fun TathyaStudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = AccentBlue,
            onPrimary = Color.White,
            background = AppBackground,
            surface = SurfaceColor,
            onBackground = Color(0xFFF4F6FA),
            onSurface = Color(0xFFF4F6FA)
        ),
        content = content
    )
}

@Composable
private fun DashboardScreen() {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }

    Surface(modifier = Modifier.fillMaxSize(), color = AppBackground) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn() + slideInVertically(initialOffsetY = { it / 18 })
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 22.dp, vertical = 24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("TATHYA STUDIO", color = MutedText, fontSize = 11.sp, letterSpacing = 2.sp)
                        Text("তোমার ক্রিয়েটিভ স্টুডিও", fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    }
                    Surface(color = SurfaceColor, shape = CircleShape) {
                        Icon(
                            Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = Color.White,
                            modifier = Modifier.padding(12.dp).size(21.dp)
                        )
                    }
                }

                Spacer(Modifier.height(34.dp))

                Text("স্বাগতম 👋", color = MutedText, fontSize = 14.sp)
                Text(
                    "আজ কী তৈরি করবে?",
                    fontSize = 29.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 5.dp)
                )

                Spacer(Modifier.height(22.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(26.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF18243B))
                ) {
                    Column(Modifier.padding(22.dp)) {
                        Surface(color = AccentBlue.copy(alpha = 0.18f), shape = RoundedCornerShape(14.dp)) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = AccentBlue,
                                modifier = Modifier.padding(11.dp).size(23.dp)
                            )
                        }
                        Spacer(Modifier.height(18.dp))
                        Text("তোমার গল্প, তোমার ভিডিও", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "ভয়েস ও ভিডিও প্রজেক্ট এক জায়গায় সাজিয়ে রাখো।",
                            color = Color(0xFFB6C2D6),
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 7.dp)
                        )
                        Spacer(Modifier.height(20.dp))
                        Button(
                            onClick = { },
                            colors = ButtonDefaults.buttonColors(containerColor = AccentBlue),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Text(" নতুন প্রজেক্ট", modifier = Modifier.padding(start = 5.dp))
                        }
                    }
                }

                Spacer(Modifier.height(28.dp))
                Text("কুইক অ্যাকশন", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(13.dp))

                ActionRow(Icons.Rounded.CloudUpload, "ফাইল আপলোড", "নতুন মিডিয়া যোগ করো")
                Spacer(Modifier.height(10.dp))
                ActionRow(Icons.Rounded.Movie, "আমার প্রজেক্ট", "তোমার কাজগুলো এক জায়গায়")

                Spacer(Modifier.weight(1f))
                Text(
                    "TATHYA STUDIO 2.0  •  EARLY BUILD",
                    color = Color(0xFF626D7D),
                    fontSize = 10.sp,
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
        }
    }
}

@Composable
private fun ActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceColor)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(color = AccentBlue.copy(alpha = 0.14f), shape = RoundedCornerShape(13.dp)) {
                Icon(icon, contentDescription = null, tint = AccentBlue, modifier = Modifier.padding(11.dp).size(22.dp))
            }
            Column(modifier = Modifier.weight(1f).padding(start = 13.dp)) {
                Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(subtitle, color = MutedText, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
            }
            Icon(Icons.Rounded.ArrowForward, contentDescription = null, tint = MutedText, modifier = Modifier.size(18.dp))
        }
    }
}
