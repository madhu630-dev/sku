import type { Config } from 'tailwindcss'

export default {
  darkMode: 'class',
  content: ['./index.html', './src/**/*.{ts,tsx}'],
  theme: {
    extend: {
      colors: {
        maroon: {
          50: '#FDF2F4',
          100: '#FCE7EB',
          700: '#7A1633',
          800: '#5D0E26',
          900: '#42081A',
        },
        cream: {
          50: '#FDFBF7',
          100: '#FAF6F0',
          200: '#F3ECE0',
        },
        gold: {
          400: '#E5C158',
          500: '#D4AF37',
          600: '#B8941F',
        },
      },
    },
  },
  plugins: [],
} satisfies Config
