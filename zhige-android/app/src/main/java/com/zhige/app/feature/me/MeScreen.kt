package com.zhige.app.feature.me

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.zhige.app.BuildConfig
import com.zhige.app.core.log.CrashLogStore
import com.zhige.app.core.network.NetworkFactory
import com.zhige.app.ui.components.formatByteSize
import com.zhige.app.ui.theme.ReaderFontScale
import com.zhige.app.ui.theme.ThemeMode
import com.zhige.app.ui.theme.ZhiGeTheme
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel

/**
 * 「我的」与偏好设置 Tab 页面（个人资料卡、学习进度统计、主题与字号调节、离线缓存管理、账号安全与登出）。
 *
 * @param onShowMessage 显示顶部/底部提示条回调
 * @param viewModel     我的页面 ViewModel
 */
@Composable
fun MeScreen(
    onShowMessage: (String) -> Unit,
    viewModel: MeViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val colors = ZhiGeTheme.colors
    val context = LocalContext.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    var showEditProfile by remember { mutableStateOf(false) }
    var showChangePassword by remember { mutableStateOf(false) }
    var showClearCacheConfirm by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }
    var lastCrashLog by remember { mutableStateOf(CrashLogStore.readLastCrash(context)) }
    var showCrashDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.refreshStats()
    }

    LaunchedEffect(state.feedbackMessage) {
        val msg = state.feedbackMessage ?: return@LaunchedEffect
        onShowMessage(msg)
        viewModel.consumeFeedback()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgPage)
            .statusBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. 个人资料卡片
        item(key = "profile") {
            val user = state.user
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.bgCanvas)
                    .border(1.dp, colors.borderDefault, RoundedCornerShape(14.dp))
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (user != null && user.avatarUrl.isNotBlank()) {
                    AsyncImage(
                        model = NetworkFactory.resolveAssetUrl(user.avatarUrl),
                        contentDescription = "用户头像",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(colors.bgMuted),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(colors.accentSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = colors.accent,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = user?.nickname?.ifBlank { user.username } ?: "知阁成员",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                        )
                        if (user?.role.equals("ADMIN", ignoreCase = true)) {
                            Text(
                                text = "站长",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.accent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.accentSoft)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "@${user?.username.orEmpty()} · ${user?.email.orEmpty()}",
                        fontSize = 12.sp,
                        color = colors.textMuted,
                    )
                    if (user != null && user.bio.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = user.bio,
                            fontSize = 12.5.sp,
                            color = colors.textSecondary,
                        )
                    }
                }
            }
        }

        // 2. 总体学习进度统计
        state.progressSummary?.let { progress ->
            item(key = "progress_card") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.bgCanvas)
                        .border(1.dp, colors.borderDefault, RoundedCornerShape(14.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "阅读统计",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        StatMetric("已读文章", "${progress.readDocCount}")
                        StatMetric("已读完", "${progress.completedDocCount}")
                        StatMetric("总体进度", "${progress.overallPercent}%")
                    }
                    if (progress.sectionProgress.isNotEmpty()) {
                        HorizontalDivider(color = colors.borderSubtle)
                        progress.sectionProgress.forEach { sec ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(sec.sectionTitle, fontSize = 12.5.sp, color = colors.textPrimary)
                                    Text(
                                        "${sec.readCount}/${sec.totalCount} (${sec.percent}%)",
                                        fontSize = 12.sp,
                                        color = colors.textMuted,
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { sec.percent.coerceIn(0, 100) / 100f },
                                    color = colors.accent,
                                    trackColor = colors.bgMuted,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(CircleShape),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. 外观与阅读偏好
        item(key = "appearance") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.bgCanvas)
                    .border(1.dp, colors.borderDefault, RoundedCornerShape(14.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "外观与阅读体验",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.textPrimary,
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("主题风格（平台统一 Teal 纸感双主题）", fontSize = 12.5.sp, color = colors.textMuted)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            val selected = mode == state.themeMode
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) colors.accentSoft else colors.bgSubtle)
                                    .border(
                                        1.dp,
                                        if (selected) colors.accent else colors.borderDefault,
                                        RoundedCornerShape(8.dp),
                                    )
                                    .clickable { viewModel.setThemeMode(mode) }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = mode.label,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) colors.accent else colors.textSecondary,
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("正文字号档位", fontSize = 12.5.sp, color = colors.textMuted)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ReaderFontScale.entries.forEach { scale ->
                            val selected = scale == state.fontScale
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) colors.accentSoft else colors.bgSubtle)
                                    .border(
                                        1.dp,
                                        if (selected) colors.accent else colors.borderDefault,
                                        RoundedCornerShape(8.dp),
                                    )
                                    .clickable { viewModel.setFontScale(scale) }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = scale.label,
                                    fontSize = 12.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) colors.accent else colors.textSecondary,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. 离线缓存与账号操作
        item(key = "actions") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.bgCanvas)
                    .border(1.dp, colors.borderDefault, RoundedCornerShape(14.dp)),
            ) {
                ActionRow(
                    icon = Icons.Rounded.DeleteSweep,
                    title = "离线缓存管理",
                    subtitle = "已缓存 ${state.cacheStats.cachedNoteCount} 篇文章 · 占用 ${formatByteSize(state.cacheStats.totalBytes)}",
                    onClick = { showClearCacheConfirm = true },
                )
                HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
                ActionRow(
                    icon = Icons.Rounded.Edit,
                    title = "编辑个人资料",
                    subtitle = "修改展示昵称、简介与头像链接",
                    onClick = { showEditProfile = true },
                )
                HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
                ActionRow(
                    icon = Icons.Rounded.LockReset,
                    title = "修改登录密码",
                    subtitle = "修改后将吊销旧设备令牌并需重新登录",
                    onClick = { showChangePassword = true },
                )
                if (!lastCrashLog.isNullOrBlank()) {
                    HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
                    ActionRow(
                        icon = Icons.Rounded.BugReport,
                        title = "查看上次闪退诊断日志",
                        subtitle = "点击查看并一键复制堆栈信息用于排查问题",
                        onClick = { showCrashDialog = true },
                    )
                }
                HorizontalDivider(color = colors.borderSubtle, modifier = Modifier.padding(horizontal = 16.dp))
                ActionRow(
                    icon = Icons.AutoMirrored.Rounded.Logout,
                    title = "退出登录",
                    subtitle = "版本 v${BuildConfig.VERSION_NAME}",
                    danger = true,
                    onClick = { showLogoutConfirm = true },
                )
            }
        }
    }

    // 编辑资料弹窗
    if (showEditProfile) {
        val user = state.user
        var nickname by remember { mutableStateOf(user?.nickname.orEmpty()) }
        var bio by remember { mutableStateOf(user?.bio.orEmpty()) }
        var avatarUrl by remember { mutableStateOf(user?.avatarUrl.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showEditProfile = false },
            title = { Text("编辑个人资料") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nickname,
                        onValueChange = { nickname = it },
                        label = { Text("昵称") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = bio,
                        onValueChange = { bio = it },
                        label = { Text("个人简介") },
                        maxLines = 3,
                    )
                    OutlinedTextField(
                        value = avatarUrl,
                        onValueChange = { avatarUrl = it },
                        label = { Text("头像 URL（可选）") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.updateProfile(nickname, bio, avatarUrl)
                        showEditProfile = false
                    },
                ) { Text("保存", color = colors.accent) }
            },
            dismissButton = {
                TextButton(onClick = { showEditProfile = false }) { Text("取消") }
            },
        )
    }

    // 修改密码弹窗
    if (showChangePassword) {
        var oldPwd by remember { mutableStateOf("") }
        var newPwd by remember { mutableStateOf("") }
        var confirmPwd by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showChangePassword = false },
            title = { Text("修改登录密码") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = oldPwd,
                        onValueChange = { oldPwd = it },
                        label = { Text("当前密码") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = newPwd,
                        onValueChange = { newPwd = it },
                        label = { Text("新密码（至少 6 位）") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = confirmPwd,
                        onValueChange = { confirmPwd = it },
                        label = { Text("确认新密码") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.changePassword(oldPwd, newPwd, confirmPwd)
                        showChangePassword = false
                    },
                ) { Text("确认修改", color = colors.accent) }
            },
            dismissButton = {
                TextButton(onClick = { showChangePassword = false }) { Text("取消") }
            },
        )
    }

    // 清空缓存确认弹窗
    if (showClearCacheConfirm) {
        AlertDialog(
            onDismissRequest = { showClearCacheConfirm = false },
            title = { Text("清空离线缓存") },
            text = { Text("将清除本地已缓存的文章正文、AI 历史记录与图片磁盘缓存（不会退出登录），确认继续吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearOfflineCaches()
                        showClearCacheConfirm = false
                    },
                ) { Text("清空", color = colors.err) }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheConfirm = false }) { Text("取消") }
            },
        )
    }

    // 崩溃诊断日志弹窗（仅在曾记录到闪退日志时显示入口）
    if (showCrashDialog && !lastCrashLog.isNullOrBlank()) {
        AlertDialog(
            onDismissRequest = { showCrashDialog = false },
            title = { Text("上次闪退诊断日志") },
            text = {
                Text(
                    text = lastCrashLog.orEmpty(),
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val content = lastCrashLog.orEmpty()
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("zhige_crash", content)))
                        }
                        onShowMessage("已复制诊断日志到剪贴板")
                        showCrashDialog = false
                    },
                ) { Text("复制日志", color = colors.accent) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        CrashLogStore.clear(context)
                        lastCrashLog = null
                        showCrashDialog = false
                    },
                ) { Text("清除", color = colors.textMuted) }
            },
        )
    }

    // 退出登录确认弹窗
    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            title = { Text("退出当前账号") },
            text = { Text("退出后需要重新输入账号与密码登录知识库，确认退出吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutConfirm = false
                        viewModel.logout()
                    },
                ) { Text("退出登录", color = colors.err) }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }) { Text("取消") }
            },
        )
    }
}

/**
 * 统计数字块组件。
 */
@Composable
private fun StatMetric(label: String, value: String) {
    val colors = ZhiGeTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = colors.accent,
        )
        Text(
            text = label,
            fontSize = 11.5.sp,
            color = colors.textMuted,
        )
    }
}

/**
 * 设置列表操作行组件。
 */
@Composable
private fun ActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = ZhiGeTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (danger) colors.err else colors.accent,
            modifier = Modifier.size(21.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Medium,
                color = if (danger) colors.err else colors.textPrimary,
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = colors.textMuted,
            )
        }
    }
}
