import { createApp } from 'vue'
import { createPinia } from 'pinia'
import '@/styles/tokens.css'
import '@/styles/reader-prose.css'
import '@/styles/main.css'
import App from '@/App.vue'
import router from '@/router'

const app = createApp(App)

app.use(createPinia())
app.use(router)

app.mount('#app')
