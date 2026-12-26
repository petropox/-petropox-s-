package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Webhook
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.TehranTime
import com.example.data.UserPreferences
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun SettingsScreen(
    userName: String,
    userEmail: String,
    preferences: UserPreferences,
    onSavePreferences: (Int, String, Boolean, String) -> Unit,
    onTestPhoneCommand: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboardManager.current

    var reportHour by remember { mutableIntStateOf(preferences.reportHour.toInt().coerceIn(0, 23)) }
    var macroUrl by remember { mutableStateOf(preferences.macroUrl) }
    var dailyEnabled by remember { mutableStateOf(preferences.dailyReportEnabled) }
    var apiKey by remember { mutableStateOf(preferences.geminiApiKey) }
    var guideExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(
        preferences.reportHour,
        preferences.macroUrl,
        preferences.dailyReportEnabled,
        preferences.geminiApiKey
    ) {
        reportHour = preferences.reportHour.toInt().coerceIn(0, 23)
        macroUrl = preferences.macroUrl
        dailyEnabled = preferences.dailyReportEnabled
        apiKey = preferences.geminiApiKey
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Profile Card
        item(key = "owner_profile") {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = userName.firstOrNull()?.toString()?.uppercase()
                                ?: userEmail.firstOrNull()?.toString()?.uppercase() ?: "ک",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = userName.ifBlank { "صاحب کارپرداز" },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = userEmail,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Preferences Card
        item(key = "preferences_card") {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "کلید هوش مصنوعی (Gemini API)",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text("کلید Gemini API") },
                        placeholder = { Text("AIza...") },
                        leadingIcon = { Icon(Icons.Rounded.Key, contentDescription = null) },
                        supportingText = {
                            Text("این کلید رایگان را از aistudio.google.com/app/apikey بگیرید. کلید فقط روی همین گوشی ذخیره می‌شود.")
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("gemini_api_key_input")
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Text(
                        text = "تنظیمات گزارش و MacroDroid",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("اعلان گزارش روزانه", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "به وقت تهران (Asia/Tehran)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = dailyEnabled,
                            onCheckedChange = { dailyEnabled = it },
                            modifier = Modifier.testTag("daily_report_switch")
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("ساعت گزارش روزانه", style = MaterialTheme.typography.bodyLarge)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { reportHour = (reportHour - 1).coerceIn(0, 23) }
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "کاهش ساعت")
                            }
                            Text(
                                text = "${TehranTime.toPersianDigits(reportHour.toString().padStart(2, '0'))}:۰۰",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            IconButton(
                                onClick = { reportHour = (reportHour + 1).coerceIn(0, 23) }
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "افزایش ساعت")
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    OutlinedTextField(
                        value = macroUrl,
                        onValueChange = { macroUrl = it },
                        label = { Text("آدرس Webhook در MacroDroid (اختیاری)") },
                        placeholder = { Text("https://trigger.macrodroid.com/...") },
                        leadingIcon = { Icon(Icons.Rounded.Webhook, contentDescription = null) },
                        supportingText = {
                            Text("فقط آدرس‌های امن https:// پذیرفته می‌شوند. در کنار اجرای داخلی روی گوشی، فرمان به MacroDroid هم فرستاده می‌شود.")
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("macro_url_input")
                    )
                    Button(
                        onClick = { onSavePreferences(reportHour, macroUrl, dailyEnabled, apiKey) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("save_settings_button")
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("ذخیره تنظیمات")
                    }
                }
            }
        }

        // Phone Command Test Pad
        item(key = "phone_test_pad") {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Smartphone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "تست سریع فرمان‌های گوشی",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onTestPhoneCommand("notify", "این یک اعلان آزمایشی از کارپرداز است.") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Notifications, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("اعلان", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = { onTestPhoneCommand("say", "سلام! دستیار کارپرداز آماده است.") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("خواندن", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = { onTestPhoneCommand("open_app", "تقویم") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("تقویم", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // Expandable Setup Guide from rahnama_va_prompt.md
        item(key = "bot_guide") {
            val promptTemplate = remember {
                """
                تو یک برنامه‌نویس ارشد Google Apps Script هستی. کد زیر یک دستیار تلگرامی با Gemini است. می‌خواهم این قابلیت را اضافه کنی: [قابلیت را بنویس].
                قوانین:
                - فقط رایگان: Apps Script و سهمیه رایگان Gemini API.
                - کلیدها فقط در Script Properties بمانند.
                - فقط صاحب بات بتواند دستور بدهد.
                - ارسال پیام یا ایمیل، حذف و خرج کردن حتماً تایید من را بخواهد.
                - اکشن جدید را هم در systemPrompt و هم در تابع run اضافه کن.
                - کد کامل و آماده جایگزینی بده و تغییرات را به فارسی توضیح بده.
                """.trimIndent()
            }
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { guideExpanded = !guideExpanded }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "راهنمای راه‌اندازی ربات تلگرام و MacroDroid",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (guideExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "باز یا بسته کردن راهنما"
                        )
                    }
                    AnimatedVisibility(visible = guideExpanded) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "مراحل ربات تلگرام (Apps Script):",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "۱. در تلگرام به @BotFather پیام دهید و با /newbot توکن بگیرید.\n" +
                                    "۲. در script.google.com کد telegram_assistant_bot.gs را قرار دهید.\n" +
                                    "۳. در Script properties دو مقدار TELEGRAM_TOKEN و GEMINI_KEY را ثبت کنید.\n" +
                                    "۴. تابع setup را یک بار اجرا کرده و در تلگرام Start بزنید.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "اتصال MacroDroid:",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = "Trigger را روی Webhook (URL) بگذارید و دو متغیر متنی command و value بسازید. آدرس Webhook (بدون بخش بعد از ?) را در کادر بالا ذخیره کنید.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = promptTemplate,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    OutlinedButton(
                                        onClick = { clipboard.setText(AnnotatedString(promptTemplate)) }
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("کپی پرامپت توسعه")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
