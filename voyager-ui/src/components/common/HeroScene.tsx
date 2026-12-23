/**
 * Vịnh đá vôi lúc mặt trời mọc. Chỉ để trang trí; neo đáy và tự cắt theo khung.
 * `band`: khung thấp và ngang, chỉ lấy dải quanh đường chân trời.
 */
export function HeroScene({ band = false }: { band?: boolean }) {
  return (
    <svg
      aria-hidden
      viewBox={band ? '0 330 1600 380' : '0 0 1600 900'}
      preserveAspectRatio="xMidYMax slice"
      className="absolute inset-0 -z-10 size-full"
    >
      <defs>
        <linearGradient id="sky" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stopColor="#00395c" />
          <stop offset="0.38" stopColor="#006aa3" />
          <stop offset="0.72" stopColor="#3fb0e0" />
          <stop offset="1" stopColor="#ffd29a" />
        </linearGradient>
        <linearGradient id="sea" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stopColor="#38b0d4" />
          <stop offset="0.35" stopColor="#0880b0" />
          <stop offset="1" stopColor="#003f66" />
        </linearGradient>
        <radialGradient id="glow">
          <stop offset="0" stopColor="#fff3d6" stopOpacity="0.95" />
          <stop offset="0.35" stopColor="#fff0d0" stopOpacity="0.4" />
          <stop offset="1" stopColor="#fff0d0" stopOpacity="0" />
        </radialGradient>
      </defs>

      <rect width="1600" height="620" fill="url(#sky)" />
      <circle cx="960" cy="520" r="300" fill="url(#glow)" />
      <circle cx="960" cy="520" r="62" fill="#fff0c9" />

      <g fill="#ffffff" opacity="0.22">
        <path d="M1090 250h210a26 26 0 0 0 0-52h-18a56 56 0 0 0-108-14 38 38 0 0 0-62 14h-22a26 26 0 0 0 0 52z" />
        <path d="M640 400h150a18 18 0 0 0 0-36h-14a40 40 0 0 0-76-10 28 28 0 0 0-44 10h-16a18 18 0 0 0 0 36z" />
      </g>

      {/* Ba lớp núi, càng gần càng đậm */}
      <path
        fill="#5bb2d6"
        d="M0 620V520c30-60 60-88 92-84 40 6 52 60 86 66 38 6 50-96 98-102 46-4 58 84 96 96 40 12 62-46 104-40 38 6 46 60 84 66 60 10 88-20 150-18 70 2 110 40 180 40 66 0 92-120 146-124 50-4 62 82 104 90 40 6 58-62 104-58 44 4 56 60 98 62 44 2 62-92 112-90 60 4 80 60 146 74v122z"
      />
      <path
        fill="#1f83b0"
        d="M0 620V470c26-40 48-62 78-58 44 8 40 96 78 104 34 8 44-34 78-28 36 6 38 60 74 68 44 10 90 20 150 64zM1130 620c20-30 34-44 60-50 30-8 30-130 78-142 52-10 58 100 92 108 30 8 40-86 84-90 46-2 50 96 82 104 26 8 44-20 74-14v84zM610 620c12-34 22-96 52-100 34-4 36 52 58 60 22 6 28-28 48-26 26 4 32 42 58 66z"
      />
      <path
        fill="#075680"
        d="M1290 640c14-40 22-150 72-160 48-8 50 84 78 92 26 8 34-52 72-50 40 4 42 54 88 60v58zM0 640v-74c34-16 52-70 88-66 44 6 40 66 74 76 28 8 50 20 78 64z"
      />

      <rect y="614" width="1600" height="286" fill="url(#sea)" />
      <g stroke="#ffe7b8" strokeLinecap="round" strokeWidth="5" opacity="0.75">
        <path d="M900 632h120M925 650h70M880 670h100M940 690h90M910 712h60" />
      </g>
      <g stroke="#c8efff" strokeLinecap="round" strokeWidth="4" opacity="0.35">
        <path d="M180 670h110M420 700h80M620 660h90M1240 690h120M1450 664h70M300 740h140M760 750h110M1120 744h130" />
      </g>

      {/* Thuyền buồm cánh dơi */}
      <g transform="translate(1090 545)">
        <path fill="#c2452d" d="M44 8c34 18 46 58 40 96H44z" />
        <path fill="#e8623f" d="M38 -20C2 8-12 56-4 104h42z" />
        <g stroke="#8f2e1c" strokeWidth="2" opacity="0.6">
          <path d="M14 14h24M2 44h36M-4 74h42M44 40h32M44 72h40" />
        </g>
        <path stroke="#3a2418" strokeWidth="4" d="M41-28v136" />
        <path fill="#4a2c1c" d="M-26 106h136c-6 22-20 32-36 32H8c-18 0-30-12-34-32z" />
      </g>
    </svg>
  )
}
