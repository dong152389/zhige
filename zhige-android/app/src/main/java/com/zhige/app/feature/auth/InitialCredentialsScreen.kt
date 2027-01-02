package com.zhige.app.feature.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhige.app.ui.theme.ZhiGeTheme
import org.koin.androidx.compose.koinViewModel

/**
 * 首次登录强制修改默认账号凭证页面（当 `user.mustChangeCredentials == true` 时强制拦截展示）。
 *
 * @param viewModel 首次凭证初始化 ViewModel
 */
@Composable
fun InitialCredentialsScreen(
    viewModel: InitialCredentialsViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val colors = ZhiGeTheme.colors

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bgPage)
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.bgCanvas)
                .border(1.dp, colors.borderDefault, RoundedCornerShape(16.dp))
                .padding(22.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = colors.warn,
                modifier = Modifier.size(30.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "首次登录安全引导",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "检测到当前正在使用初始默认凭证，请先完成用户名、邮箱与强密码修改后继续访问知阁。",
                fontSize = 13.5.sp,
                color = colors.textSecondary,
                lineHeight = 20.sp,
            )

            Spacer(modifier = Modifier.height(18.dp))

            OutlinedTextField(
                value = state.currentPassword,
                onValueChange = { v -> viewModel.updateForm { it.copy(currentPassword = v) } },
                label = { Text("当前默认密码") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = state.username,
                onValueChange = { v -> viewModel.updateForm { it.copy(username = v) } },
                label = { Text("新用户名（3~32位）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = state.email,
                onValueChange = { v -> viewModel.updateForm { it.copy(email = v) } },
                label = { Text("绑定邮箱") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = state.newPassword,
                onValueChange = { v -> viewModel.updateForm { it.copy(newPassword = v) } },
                label = { Text("新密码（至少 8 位）") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = state.confirmPassword,
                onValueChange = { v -> viewModel.updateForm { it.copy(confirmPassword = v) } },
                label = { Text("确认新密码") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            if (!state.error.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = state.error.orEmpty(),
                    fontSize = 13.sp,
                    color = colors.err,
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Button(
                onClick = viewModel::submit,
                enabled = !state.submitting,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.accent,
                    contentColor = colors.onAccent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                if (state.submitting) {
                    CircularProgressIndicator(
                        color = colors.onAccent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    Text("保存并进入知阁", fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
                onClick = viewModel::logout,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            ) {
                Text("退出当前账号", color = colors.textMuted)
            }
        }
    }
}
