<script setup lang="ts">
withDefaults(
  defineProps<{
    size?: number
    showLabel?: boolean
  }>(),
  {
    size: 24,
    showLabel: false,
  },
)
</script>

<template>
  <span class="inline-flex items-center gap-2 select-none">
    <svg
      :width="size"
      :height="size"
      viewBox="0 0 32 32"
      fill="none"
      aria-hidden="true"
      class="shrink-0"
    >
      <rect width="32" height="32" rx="8" fill="var(--zg-accent)" />
      <path
        d="M8.5 11.5L16 7.5L23.5 11.5L16 15.5L8.5 11.5Z"
        fill="var(--zg-text-on-accent)"
        fill-opacity="0.96"
      />
      <path
        d="M8.5 16L16 20L23.5 16"
        stroke="var(--zg-text-on-accent)"
        stroke-opacity="0.72"
        stroke-width="2"
        stroke-linecap="round"
        stroke-linejoin="round"
      />
      <path
        d="M8.5 20.5L16 24.5L23.5 20.5"
        stroke="var(--zg-text-on-accent)"
        stroke-opacity="0.9"
        stroke-width="2"
        stroke-linecap="round"
        stroke-linejoin="round"
      />
    </svg>
    <span v-if="showLabel" class="inline-flex items-baseline gap-1.5">
      <span class="text-[15.5px] font-semibold tracking-tight text-ink-primary">知阁</span>
      <span class="hidden text-[11px] font-medium tracking-wide text-ink-faint sm:inline">ZhiGe</span>
    </span>
  </span>
</template>
