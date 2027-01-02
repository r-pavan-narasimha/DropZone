const paths = {
  add: 'M12 5v14M5 12h14',
  arrow: 'M4 12h16m-6-6 6 6-6 6',
  back: 'M20 12H4m6-6-6 6 6 6',
  enter: 'M14 4h5a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-5M3 12h12m-5-5 5 5-5 5',
  moon: 'M21 13a9 9 0 0 1-10-10A9 9 0 1 0 21 13Z',
  sun: 'M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1 1m12 12 1 1M5 19l1-1M18 6l1-1M17 12a5 5 0 1 1-10 0 5 5 0 1 1 10 0',
  help: 'M22 12a10 10 0 1 1-20 0 10 10 0 0 1 20 0M9 9a3 3 0 1 1 4 2.8q-1 .4-1 2M12 17h.01',
  clock: 'M21.5 12a9.5 9.5 0 1 1-19 0 9.5 9.5 0 1 1 19 0M12 6v6l4 2',
  shield:
    'M12 2 3.8 5.5V11c0 5 3.2 8.5 8.2 11 5-2.5 8.2-6 8.2-11V5.5ZM8.5 12l2.3 2.3 4.8-5',
  users:
    'M14 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0M2 20a8 6 0 0 1 16 0M17 5a3.5 3.5 0 0 1 0 6.5M19 15q3 1 3 5',
  x: 'M6 6l12 12M18 6 6 18',
  chat: 'M21 12a9 9 0 0 1-12 8.5L3 22l1.4-5.4A9 9 0 1 1 21 12ZM8 12h.1m3.9 0h.1m3.9 0h.1',
  files:
    'M2 7a2 2 0 0 1 2-2h5l2 2h9a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2ZM2 11h20',
  copy: 'M8 8h12v13H8zM4 16V3h12',
  check: 'M4 12l5 5L20 6',
  link: 'M10 14a5 5 0 0 0 7 0l3-3a5 5 0 0 0-7-7l-2 2M14 10a5 5 0 0 0-7 0l-3 3a5 5 0 0 0 7 7l2-2',
  leave: 'M10 4H4v16h6M9 12h12m-5-5 5 5-5 5',
  lock: 'M5 10h14v11H5zM8 10V7a4 4 0 0 1 8 0v3',
};
export type IconName = keyof typeof paths;
export function Icon({ name, size = 20 }: { name: IconName; size?: number }) {
  return (
    <svg
      aria-hidden="true"
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.85"
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      <path d={paths[name]} />
    </svg>
  );
}
export function Plane() {
  return (
    <svg aria-hidden="true" viewBox="0 0 64 57" fill="none">
      <path d="M2 22 60 2 42 54 24 38 16 53 14 32Z" fill="#6e50e8" />
      <path d="M2 22 60 2 17 32Z" fill="#a593ff" />
      <path d="M17 32 60 2 24 38 16 53Z" fill="#4329ab" />
      <path d="M24 38 60 2 42 54Z" fill="#795df5" />
      <path d="M17 32 60 2 21 35 16 53Z" fill="#dfd8ff" />
    </svg>
  );
}
