import { createApp } from 'vue'
import { createPinia } from 'pinia'
import '@/styles/tokens.css'
import '@/styles/reader-prose.css'
import '@/styles/main.css'
import App from '@/App.vue'
import router from '@/router'

/**
 * 知阁前端应用入口：加载设计令牌与样式、注册 Pinia 状态管理与路由并挂载根组件。
 */
const app = createApp(App)

app.use(createPinia())
app.use(router)

app.mount('#app')
