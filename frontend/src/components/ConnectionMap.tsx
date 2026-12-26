import type { ConnectionState } from '../types/health';

export function ConnectionMap({ state }: { state: ConnectionState }) {
  return (
    <svg
      aria-hidden="true"
      viewBox="0 0 440 160"
      className="w-full max-w-[440px] mx-auto"
      fill="none"
    >
      <defs>
        <pattern id="dots" width="16" height="16" patternUnits="userSpaceOnUse">
          <circle cx="2" cy="2" r="1" fill="#c7c8e6" />
        </pattern>
        <radialGradient id="fade">
          <stop offset="0.25" stopColor="white" />
          <stop offset="1" stopColor="white" stopOpacity="0" />
        </radialGradient>
        <mask id="edge">
          <ellipse cx="220" cy="80" rx="220" ry="106" fill="url(#fade)" />
        </mask>
      </defs>
      <rect width="440" height="160" fill="url(#dots)" mask="url(#edge)" />
      <path
        d="M84 74H356"
        stroke="#aba9dd"
        strokeDasharray="4 6"
        strokeWidth="2"
      />
      {[88, 352].map((x) => (
        <g key={x}>
          <rect
            x={x - 33}
            y="46"
            width="66"
            height="66"
            rx="18"
            fill="#e1def8"
          />
          <rect
            x={x - 33}
            y="41"
            width="66"
            height="66"
            rx="18"
            fill="white"
            stroke="#dcdaf2"
          />
        </g>
      ))}
      <g
        stroke="#604ad9"
        strokeWidth="2.4"
        strokeLinecap="round"
        strokeLinejoin="round"
      >
        <rect x="72" y="61" width="32" height="22" rx="3" />
        <path d="M84 83v6m8-6v6m-13 0h18" />
        {[60, 76].map((y) => (
          <g key={y}>
            <rect x="336" y={y} width="32" height="12" rx="3" />
            <path d={`M342 ${y + 6}h2m5 0h1`} />
          </g>
        ))}
      </g>
      <g fill="#64617d" fontSize="13" fontWeight="600" textAnchor="middle">
        <text x="88" y="134">
          Browser
        </text>
        <text x="352" y="134">
          API
        </text>
      </g>
      <circle cx="220" cy="74" r="29" fill="currentColor" opacity=".10" />
      <circle cx="220" cy="74" r="19" fill="currentColor" />
      <path
        d={
          state === 'online'
            ? 'M212 74l5 5 11-11'
            : state === 'checking'
              ? 'M213 74h14'
              : 'M220 66v9m0 6v.1'
        }
        stroke="white"
        strokeWidth="3"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  );
}
