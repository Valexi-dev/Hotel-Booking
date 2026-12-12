/** JSP 表现层的 Tailwind 构建配置（与 React 对照版共用品牌主题）。 */
module.exports = {
  content: [
    './backend-jsp/src/main/webapp/**/*.jsp',
    './backend-jsp/src/main/webapp/**/*.jspf',
    './backend-jsp/src/main/webapp/assets/*.js',
    // 拆分后的独立脚本（看板、预订向导）也要参与扫描，避免重新构建时丢样式
    './backend-jsp/src/main/webapp/assets/js/*.js'
  ],
  darkMode: 'class',
  theme: {
    extend: {
      colors: {
        primary: { DEFAULT: '#263D35', light: '#8FA79A', dark: '#1B2B25' },
        secondary: { DEFAULT: '#806645', light: '#C9B593', dark: '#665033' },
        accent: { gold: '#B49A72' },
        luxury: {
          bg: '#F3EFE6',
          card: '#FFFFFF',
          text: '#393832',
          darkBg: '#1B2621',
          darkCard: '#24312B'
        }
      },
      fontFamily: {
        serif: ['"Playfair Display"', 'Georgia', '"Songti SC"', 'serif'],
        sans: ['Inter', 'system-ui', 'sans-serif']
      }
    }
  },
  safelist: [
    'hidden', 'flex', 'block', 'grid',
    'bg-primary', 'bg-primary/10', 'bg-primary/5', 'bg-secondary', 'bg-white', 'bg-gray-50',
    'text-primary', 'text-white', 'text-gray-400', 'text-gray-500', 'text-gray-600',
    'text-gray-800', 'text-gray-900', 'text-red-500', 'text-amber-500', 'text-blue-500',
    'border-primary', 'border-gray-100', 'border-gray-200', 'border-red-100',
    'ring-2', 'ring-primary/40', 'ring-primary/20', 'ring-offset-2', 'scale-105', 'scale-110',
    'opacity-80', 'opacity-100', 'opacity-30', 'opacity-50',
    'bg-primary/5', 'bg-red-50', 'bg-emerald-50/60', 'bg-blue-50/60', 'bg-black/50',
    'text-primary/20'
  ]
};
