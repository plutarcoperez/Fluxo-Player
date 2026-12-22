package com.ppf.fluxo.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ppf.fluxo.R
import kotlinx.coroutines.delay

@Composable
fun FluxoSplashScreen(
    onFinish: () -> Unit
) {
    // Animaciones escalonadas
    val logoAlpha = remember { Animatable(0f) }
    val logoScale = remember { Animatable(0.85f) }
    val nameAlpha = remember { Animatable(0f) }
    val taglineAlpha = remember { Animatable(0f) }
    val signatureAlpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        // 1. Logo entra primero
        logoAlpha.animateTo(1f, tween(700))
        logoScale.animateTo(1f, tween(700))

        delay(200)

        // 2. Nombre entra después
        nameAlpha.animateTo(1f, tween(500))

        delay(200)

        // 3. Tagline entra al final
        taglineAlpha.animateTo(1f, tween(500))

        delay(300)

        // 4. Firma PPF Solutions aparece sutilmente
        signatureAlpha.animateTo(1f, tween(600))

        // 5. Pausa para apreciar el diseño completo
        delay(1500)

        // 6. Fade out global
        logoAlpha.animateTo(0f, tween(400))
        nameAlpha.animateTo(0f, tween(400))
        taglineAlpha.animateTo(0f, tween(400))
        signatureAlpha.animateTo(0f, tween(400))

        onFinish()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B1020)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Logo PNG
            Image(
                painter = painterResource(id = R.drawable.fluxo_logo_neon),
                contentDescription = "Fluxo Logo",
                modifier = Modifier
                    .size(220.dp)
                    .alpha(logoAlpha.value)
            )

            Spacer(Modifier.height(24.dp))

            // Nombre "Fluxo" con tipografía espaciada
            Text(
                text = "F L U X O",
                fontSize = 32.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF7C5CFF),
                letterSpacing = 4.sp,
                modifier = Modifier.alpha(nameAlpha.value)
            )

            Spacer(Modifier.height(8.dp))

            // Tagline
            Text(
                text = "Tu música. Tu flujo.",
                fontSize = 14.sp,
                fontWeight = FontWeight.Normal,
                color = Color(0xFF8A92A8),
                letterSpacing = 1.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.alpha(taglineAlpha.value)
            )
        }

        // Firma PPF Solutions en la esquina inferior
        Text(
            text = "PPF Solutions",
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = Color(0xFF8A92A8).copy(alpha = 0.6f),
            letterSpacing = 1.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 32.dp)
                .alpha(signatureAlpha.value)
        )
    }
}
