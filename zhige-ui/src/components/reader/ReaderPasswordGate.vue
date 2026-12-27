<script setup lang="ts">
import { computed, ref } from 'vue'
import { AlertCircle, ArrowLeft, BookOpen, Eye, EyeOff, LoaderCircle, Lock, Unlock } from 'lucide-vue-next'
import { BOOK_CATEGORY_LABELS, type BookCategory } from '@/types/kb'
import type { BookPasswordTeaser } from '@/types/reader'
import { getAvatarInitial } from '@/utils/format'
import { isSafeMediaUrl } from '@/utils/kb'

const props = defineProps<{
  teaser: BookPasswordTeaser | null
  username: string
  bookSlug: string
  submitting: boolean
  errorMessage: string
}>()

const emit = defineEmits<{
  submit: [password: string]
  'clear-error': []
}>()

const password = ref('')
const showPassword = ref(false)
const coverError = ref(false)
const avatarError = ref(false)

const bookName = computed(() => props.teaser?.name || props.bookSlug)
const ownerUsername = computed(() => props.teaser?.ownerUsername || props.username)
const ownerDisplayName = computed(
  () => props.teaser?.ownerNickname || props.teaser?.ownerUsername || props.username,
)
const categoryLabel = computed(() => {
  const raw = props.teaser?.category
  if (!raw) return ''
  return BOOK_CATEGORY_LABELS[raw as BookCategory] ?? raw
})
const safeCoverUrl = computed(() =>
  !coverError.value && isSafeMediaUrl(props.teaser?.coverUrl)
    ? props.teaser!.coverUrl.trim()
    : null,
)
const safeAvatarUrl = computed(() =>
  !avatarError.value && isSafeMediaUrl(props.teaser?.ownerAvatarUrl)
    ? props.teaser!.ownerAvatarUrl.trim()
    : null,
)
const canSubmit = computed(() => !props.submitting && password.value.trim().length > 0)

function handleInput(): void {
  if (props.errorMessage) {
    emit('clear-error')
  }
}

function handleSubmit(): void {
  if (!canSubmit.value) return
  emit('submit', password.value)
}
</script>

<template>
  <section class="rpg-stage">
    <div class="rpg-glow" aria-hidden="true" />

    <div class="rpg-card">
      <!-- 顶部锁徽章 -->
      <div class="rpg-badge-row">
        <span class="rpg-lock-pill">
          <Lock :size="12.5" />
          <span>加密知识库</span>
        </span>
        <span v-if="categoryLabel" class="rpg-category-pill">{{ categoryLabel }}</span>
      </div>

      <!-- 脱敏知识库预览 -->
      <div class="rpg-book-preview">
        <div class="rpg-cover">
          <img
            v-if="safeCoverUrl"
            :src="safeCoverUrl"
            :alt="bookName"
            @error="coverError = true"
          />
          <span v-else class="rpg-monogram">
            <BookOpen :size="20" :stroke-width="1.75" />
          </span>
        </div>

        <div class="rpg-book-info">
          <h1 class="rpg-title">{{ bookName }}</h1>
          <RouterLink :to="`/@${encodeURIComponent(ownerUsername)}`" class="rpg-author">
            <span class="rpg-avatar">
              <img
                v-if="safeAvatarUrl"
                :src="safeAvatarUrl"
                :alt="ownerDisplayName"
                @error="avatarError = true"
              />
              <span v-else>{{ getAvatarInitial(ownerDisplayName) }}</span>
            </span>
            <span class="rpg-author-name">{{ ownerDisplayName }}</span>
            <span class="rpg-author-handle">@{{ ownerUsername }}</span>
          </RouterLink>
        </div>
      </div>

      <p v-if="teaser?.description" class="rpg-desc">
        {{ teaser.description }}
      </p>

      <!-- 密码验证表单 -->
      <form class="rpg-form" @submit.prevent="handleSubmit">
        <label for="book-access-password" class="rpg-label">
          请输入访问密码以解锁阅读内容
        </label>

        <div class="rpg-input-wrap" :class="{ 'has-error': Boolean(errorMessage) }">
          <Lock :size="15" class="rpg-input-icon" />
          <input
            id="book-access-password"
            v-model="password"
            :type="showPassword ? 'text' : 'password'"
            class="rpg-input"
            placeholder="输入访问密码..."
            autocomplete="current-password"
            autofocus
            :disabled="submitting"
            @input="handleInput"
          />
          <button
            type="button"
            class="rpg-eye-btn"
            :aria-label="showPassword ? '隐藏密码' : '显示密码'"
            @click="showPassword = !showPassword"
          >
            <EyeOff v-if="showPassword" :size="15" />
            <Eye v-else :size="15" />
          </button>
        </div>

        <div v-if="errorMessage" class="rpg-error" role="alert">
          <AlertCircle :size="14" class="rpg-error-icon" />
          <span>{{ errorMessage }}</span>
        </div>

        <button type="submit" class="rpg-submit" :disabled="!canSubmit">
          <LoaderCircle v-if="submitting" :size="15" class="rpg-spin" />
          <Unlock v-else :size="15" />
          <span>{{ submitting ? '正在验证...' : '验证并解锁阅读' }}</span>
        </button>
      </form>

      <div class="rpg-footer">
        <RouterLink to="/" class="rpg-back-link">
          <ArrowLeft :size="13.5" />
          <span>返回发现广场</span>
        </RouterLink>
        <span class="rpg-hint">解锁凭据仅在当前会话保留</span>
      </div>
    </div>
  </section>
</template>

<style scoped>
.rpg-stage {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: calc(100vh - var(--zg-header-height));
  padding: 40px 20px 64px;
  background-image: radial-gradient(var(--zg-grid-dot) 1px, transparent 1px);
  background-size: 22px 22px;
  overflow: hidden;
}

.rpg-glow {
  position: absolute;
  inset: 0;
  pointer-events: none;
  background: var(--zg-hero-glow);
}

.rpg-card {
  position: relative;
  width: 100%;
  max-width: 448px;
  padding: 28px;
  border-radius: var(--zg-radius-xl);
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-bg-elevated);
  box-shadow: var(--zg-shadow-card);
  transition: var(--zg-theme-transition);
}

.rpg-badge-row {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 18px;
}

.rpg-lock-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 3px 10px;
  border-radius: 999px;
  border: 1px solid var(--zg-callout-warning-border);
  background-color: var(--zg-callout-warning-bg);
  color: var(--zg-callout-warning-title);
  font-size: 11.5px;
  font-weight: 580;
}

.rpg-category-pill {
  display: inline-flex;
  align-items: center;
  padding: 3px 9px;
  border-radius: 999px;
  background-color: var(--zg-bg-muted);
  color: var(--zg-text-muted);
  font-size: 11.5px;
  font-weight: 520;
}

.rpg-book-preview {
  display: flex;
  align-items: center;
  gap: 14px;
}

.rpg-cover {
  width: 56px;
  height: 56px;
  border-radius: var(--zg-radius-lg);
  border: 1px solid var(--zg-border-default);
  background-color: var(--zg-accent-soft);
  overflow: hidden;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
}

.rpg-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.rpg-monogram {
  color: var(--zg-accent-text);
  display: inline-flex;
}

.rpg-book-info {
  min-width: 0;
  flex: 1;
}

.rpg-title {
  margin: 0;
  font-size: 19px;
  font-weight: 680;
  letter-spacing: -0.02em;
  line-height: 1.3;
  color: var(--zg-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.rpg-author {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-top: 6px;
  font-size: 12.5px;
  color: var(--zg-text-muted);
  text-decoration: none;
  max-width: 100%;
  transition: color 140ms var(--zg-ease);
}

.rpg-author:hover {
  color: var(--zg-accent-text);
}

.rpg-avatar {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 18px;
  height: 18px;
  border-radius: 999px;
  overflow: hidden;
  background-color: var(--zg-accent-soft);
  color: var(--zg-accent-text);
  font-size: 10px;
  font-weight: 650;
  flex-shrink: 0;
}

.rpg-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.rpg-author-name {
  font-weight: 550;
  color: var(--zg-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.rpg-author-handle {
  font-family: var(--zg-font-mono);
  font-size: 11.5px;
  color: var(--zg-text-faint);
}

.rpg-desc {
  margin: 14px 0 0;
  font-size: 13.5px;
  line-height: 1.65;
  color: var(--zg-text-muted);
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.rpg-form {
  margin-top: 22px;
  padding-top: 20px;
  border-top: 1px solid var(--zg-border-subtle);
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.rpg-label {
  font-size: 12.5px;
  font-weight: 550;
  color: var(--zg-text-secondary);
}

.rpg-input-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 42px;
  padding: 0 8px 0 12px;
  border-radius: var(--zg-radius-md);
  border: 1px solid var(--zg-border-strong);
  background-color: var(--zg-bg-subtle);
  transition: border-color 140ms var(--zg-ease), box-shadow 140ms var(--zg-ease),
    background-color 140ms var(--zg-ease);
}

.rpg-input-wrap:focus-within {
  border-color: var(--zg-accent);
  background-color: var(--zg-bg-canvas);
  box-shadow: 0 0 0 3px var(--zg-accent-soft);
}

.rpg-input-wrap.has-error {
  border-color: var(--zg-status-err);
  box-shadow: 0 0 0 3px var(--zg-status-err-bg);
}

.rpg-input-icon {
  color: var(--zg-text-faint);
  flex-shrink: 0;
}

.rpg-input {
  flex: 1;
  min-width: 0;
  height: 100%;
  border: 0;
  outline: none;
  background: transparent;
  color: var(--zg-text-primary);
  font-family: var(--zg-font-sans);
  font-size: 14px;
}

.rpg-input::placeholder {
  color: var(--zg-text-faint);
}

.rpg-eye-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border: 0;
  border-radius: 6px;
  background: transparent;
  color: var(--zg-text-faint);
  cursor: pointer;
  flex-shrink: 0;
  transition: background-color 120ms var(--zg-ease), color 120ms var(--zg-ease);
}

.rpg-eye-btn:hover {
  background-color: var(--zg-bg-hover);
  color: var(--zg-text-primary);
}

.rpg-error {
  display: flex;
  align-items: flex-start;
  gap: 7px;
  padding: 9px 11px;
  border-radius: var(--zg-radius-md);
  border: 1px solid var(--zg-callout-danger-border);
  background-color: var(--zg-status-err-bg);
  color: var(--zg-status-err);
  font-size: 12.5px;
  line-height: 1.5;
}

.rpg-error-icon {
  margin-top: 2px;
  flex-shrink: 0;
}

.rpg-submit {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 7px;
  height: 40px;
  width: 100%;
  border: 0;
  border-radius: var(--zg-radius-md);
  background-color: var(--zg-accent);
  color: var(--zg-text-on-accent);
  font-family: var(--zg-font-sans);
  font-size: 13.5px;
  font-weight: 600;
  cursor: pointer;
  transition: background-color 140ms var(--zg-ease), opacity 140ms var(--zg-ease);
}

.rpg-submit:hover:not(:disabled) {
  background-color: var(--zg-accent-hover);
}

.rpg-submit:disabled {
  opacity: 0.52;
  cursor: not-allowed;
}

.rpg-spin {
  animation: rpg-rotate 0.85s linear infinite;
}

@keyframes rpg-rotate {
  to {
    transform: rotate(360deg);
  }
}

.rpg-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px solid var(--zg-border-subtle);
  font-size: 12px;
}

.rpg-back-link {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--zg-text-secondary);
  text-decoration: none;
  transition: color 140ms var(--zg-ease);
}

.rpg-back-link:hover {
  color: var(--zg-accent-text);
}

.rpg-hint {
  color: var(--zg-text-faint);
}

@media (max-width: 480px) {
  .rpg-card {
    padding: 22px 18px;
  }

  .rpg-footer {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
