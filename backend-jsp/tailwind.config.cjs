// 【文件导读】tailwind.config.cjs 是 JSP 主站的 Tailwind CSS 构建配置。Tailwind 是“按需生成工具类”的 CSS 框架：JSP 和 JS 里写 class='bg-primary text-white ...'，构建工具扫描源码，只把真正用到的类生成到 assets/app.css。
// 谁在用：不是 Java 代码读取它，而是开发者按 README 在仓库根目录运行命令：node frontend/node_modules/tailwindcss/lib/cli.js -c backend-jsp/tailwind.config.cjs -i backend-jsp/src/main/webapp/assets/tailwind-input.css -o backend-jsp/src/main/webapp/assets/app.css --minify。
// 它决定三件事：① content 告诉 Tailwind 去扫描哪些 JSP、JSPF、JS 文件找类名；② theme 定义品牌色板和字体，让 bg-primary、text-luxury-text、font-serif 这些类可用；③ safelist 强制保留那些由 JS 动态拼接、扫描器发现不了的类。
// 和 React 对照版的关系：frontend/tailwind.config.js 定义了同样的颜色和字体，两套界面视觉统一；本文件额外加了 JSP 扫描路径和 safelist。
// 重要：修改本文件或页面类名后必须重新执行上面的构建命令生成 app.css，否则页面样式不会更新；Docker 构建不会自动做这一步。
// 读法提示：下面 content 的路径是相对“执行命令时的工作目录”解析的（Tailwind 默认行为），所以命令必须在仓库根目录运行，否则扫描不到任何 JSP，生成的 app.css 几乎为空。
/** JSP 表现层的 Tailwind 构建配置（与 React 对照版共用品牌主题）。 */
module.exports = {
  // content：扫描范围。Tailwind 会读取这些文件里出现的完整类名字符串（比如 rounded-3xl、hover:bg-primary-dark），把它们生成到 app.css。
  // 注意路径前缀是 ./backend-jsp/...，这是相对仓库根目录的写法：从根目录执行构建命令时能找到文件；如果 cd 到 backend-jsp 里执行，路径会变成 backend-jsp/backend-jsp/...，扫不到类，页面会大面积失去样式。
  // ** 表示任意层级子目录，*.jsp 和 *.jspf 覆盖 WEB-INF/views 下的页面和 includes 里的公共片段。
  content: [
    // 扫描所有 JSP 页面（home、hotel-detail、book、三个控制台等）；页面里直接写的 Tailwind 类名靠这一行收集。
    './backend-jsp/src/main/webapp/**/*.jsp',
    // 扫描公共片段（head、navbar、footer、taglibs），导航栏和页脚的类名在这里。
    './backend-jsp/src/main/webapp/**/*.jspf',
    // 扫描 assets 下的主脚本 app.js：toast 提示、通知下拉等由它动态写出的类名（如 lux-toast、fixed top-24 right-6）需要被收集。
    './backend-jsp/src/main/webapp/assets/*.js',
    // 扫描 assets/js 下拆分出来的独立脚本（booking-wizard.js、admin-dashboard.js 等），它们切换页签、步骤、弹窗时用到的类名也要生成，否则重新构建后会丢样式。
    // 拆分后的独立脚本（看板、预订向导）也要参与扫描，避免重新构建时丢样式
    './backend-jsp/src/main/webapp/assets/js/*.js'
  ],
  // darkMode 设为 'class'：Tailwind 的 dark: 前缀类（例如 dark:bg-luxury-darkBg）只有在祖先元素带 class='dark' 时才生效，而不是跟随系统 prefers-color-scheme。
  // 如实说明：当前 JSP 页面里没有找到切换 dark 类的代码，这个配置与 React 对照版保持一致，属于预留能力；真正生效的暗色相关样式是 tailwind-input.css 里的 .dark .glass。
  darkMode: 'class',
  // theme.extend：在 Tailwind 默认主题基础上扩展（extend 不会覆盖默认颜色和字体，只是追加），下面定义的颜色会变成 bg-primary、text-secondary-light、border-accent-gold、bg-luxury-bg 这类工具类。
  theme: {
    extend: {
      // 品牌色板：primary 主色是墨绿色（DEFAULT #263D35，light #8FA79A，dark #1B2B25）；secondary 是古铜棕（DEFAULT #806645，light #C9B593，dark #665033）；accent.gold 是金色点缀 #B49A72；luxury 是页面底色与文字色（bg #F3EFE6 米白、card #FFFFFF、text #393832、darkBg #1B2621、darkCard #24312B）。
      // DEFAULT 的作用：写 bg-primary 时用 DEFAULT 的值，写 bg-primary-dark、text-primary-light 时用对应子键；带斜杠的写法如 bg-primary/10 表示 10% 不透明度的主色，用于浅色底纹。
      // 这些颜色值同时出现在 tailwind-input.css 的滚动条、glass 和 404/500 页面内联样式中，改色要一起改。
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
      // 字体：serif 用于标题（Playfair Display，回退 Georgia 和宋体），sans 用于正文（Inter，回退 system-ui）；字体文件由 head.jspf 里的 Google Fonts 链接加载，离线时自动回退到系统字体。
      // 对应页面里的 font-serif、font-sans 类，以及 tailwind-input.css 里 body 和 h1 到 h6 的字体设置。
      fontFamily: {
        serif: ['"Playfair Display"', 'Georgia', '"Songti SC"', 'serif'],
        sans: ['Inter', 'system-ui', 'sans-serif']
      }
    }
  },
  // safelist：强制生成的类名清单。Tailwind 只认扫描到的完整字符串，如果类名是 JS 运行时拼出来的（例如 classList.add('hidden') 这种只以片段出现，或按状态拼接颜色类），扫描器可能漏掉；列在这里的类无论是否被扫描到都会保留在 app.css 中。
  // 例如 hidden、flex、block、grid 用来控制弹窗和面板显隐；bg-primary/10、ring-primary/40、scale-105 等用于按钮、卡片和校验失败的边框环。
  // 注意：safelist 里的类会增大 app.css 体积，不要把所有类都塞进来；列表里 bg-primary/5 出现了两次，属于无害的重复，Tailwind 会去重。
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
