import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '');
  const user = env.TICKETFLOW_USER_URL || 'http://localhost:8081';
  const booking = env.TICKETFLOW_BOOKING_URL || 'http://localhost:8082';
  const notifications = env.TICKETFLOW_NOTIFICATION_URL || 'http://localhost:8084';
  const proxy = {
    '/api/users': { target: user, changeOrigin: true },
    '/api/notifications': { target: notifications, changeOrigin: true },
    '/api': { target: booking, changeOrigin: true },
  };
  return {
    plugins: [react()],
    server: { host: '0.0.0.0', port: 5173, strictPort: true, proxy },
    preview: { host: '0.0.0.0', port: 4173, proxy },
  };
});
