/** @type {import('tailwindcss').Config} */
export default {
  content: [
    "./index.html",
    "./src/**/*.{js,ts,jsx,tsx}",
  ],
  darkMode: 'class',
  theme: {
    extend: {
      colors: {
        primary: {
          DEFAULT: '#263D35',
          light: '#8FA79A',
          dark: '#1B2B25',
        },
        secondary: {
          DEFAULT: '#806645',
          light: '#C9B593',
          dark: '#665033',
        },
        accent: {
          gold: '#B49A72',
        },
        luxury: {
          bg: '#F3EFE6',
          card: '#FFFFFF',
          text: '#393832',
          darkBg: '#1B2621',
          darkCard: '#24312B',
        }
      },
      fontFamily: {
        serif: ['"Playfair Display"', 'Georgia', 'serif'],
        sans: ['Inter', 'system-ui', 'sans-serif'],
      }
    },
  },
  plugins: [],
}
