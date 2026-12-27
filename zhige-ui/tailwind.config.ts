import type { Config } from 'tailwindcss'

const config: Config = {
  darkMode: 'class',
  content: ['./index.html', './src/**/*.{vue,ts,tsx}'],
  corePlugins: {
    // 禁用 preflight 避免覆盖 Naive UI 组件基础样式；基础重置由 src/styles/main.css 精准维护
    preflight: false,
  },
  theme: {
    extend: {
      colors: {
        canvas: 'var(--zg-bg-canvas)',
        subtle: 'var(--zg-bg-subtle)',
        elevated: 'var(--zg-bg-elevated)',
        muted: 'var(--zg-bg-muted)',
        line: {
          subtle: 'var(--zg-border-subtle)',
          DEFAULT: 'var(--zg-border-default)',
          strong: 'var(--zg-border-strong)',
        },
        ink: {
          primary: 'var(--zg-text-primary)',
          secondary: 'var(--zg-text-secondary)',
          muted: 'var(--zg-text-muted)',
          faint: 'var(--zg-text-faint)',
        },
        accent: {
          DEFAULT: 'var(--zg-accent)',
          hover: 'var(--zg-accent-hover)',
          soft: 'var(--zg-accent-soft)',
          border: 'var(--zg-accent-border)',
          text: 'var(--zg-accent-text)',
        },
      },
      fontFamily: {
        sans: ['var(--zg-font-sans)'],
        mono: ['var(--zg-font-mono)'],
      },
      borderRadius: {
        card: '12px',
        control: '8px',
      },
      boxShadow: {
        soft: 'var(--zg-shadow-soft)',
        card: 'var(--zg-shadow-card)',
        popover: 'var(--zg-shadow-popover)',
      },
      maxWidth: {
        prose: '740px',
      },
    },
  },
  plugins: [],
}

export default config
