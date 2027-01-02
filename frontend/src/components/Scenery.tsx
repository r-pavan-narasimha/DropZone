// Fixed seed keeps the silhouettes identical across renders and theme switches.
function landscape() {
  let seed = 147;
  function random() {
    seed = (seed * 16807) % 2147483647;
    return seed / 2147483647;
  }
  type Point = [number, number];
  function rough(points: Point[], scale: number) {
    const result: Point[] = [];
    function edge(a: Point, b: Point) {
      const span = b[0] - a[0];
      if (span < 4) {
        result.push(a);
        return;
      }
      const mid: Point = [
        (a[0] + b[0]) / 2,
        (a[1] + b[1]) / 2 + (random() - 0.5) * Math.sqrt(span) * scale,
      ];
      edge(a, mid);
      edge(mid, b);
    }
    for (let i = 1; i < points.length; i++) edge(points[i - 1], points[i]);
    result.push(points[points.length - 1]);
    return result;
  }
  function trace(points: Point[]) {
    return points
      .map(([x, y]) => Math.round(x) + ',' + Math.round(y))
      .join(' ');
  }
  function ridge(
    points: Point[],
    color: string,
    scale = 1.5,
    treeSize = 0,
    base = 440,
  ) {
    const line = rough(points, scale);
    const end = line[line.length - 1];
    return (
      <g fill={color}>
        <polygon
          points={trace([...line, [end[0], base], [line[0][0], base]])}
        />
        {treeSize > 0 &&
          line.map(([x, y], i) => {
            const h =
              treeSize *
              (0.14 + random() * 0.95) *
              (0.16 + Math.pow(Math.abs(720 - x) / 720, 2));
            return (
              <use
                key={i}
                href="#fir"
                transform={`translate(${x} ${y + 4}) scale(${h / 100})`}
              />
            );
          })}
      </g>
    );
  }
  let fir = 'M0 -100';
  for (let row = 1; row < 22; row++) {
    const y = -100 + row * 4;
    const w = (row + 4) * (0.58 + random() * 0.33);
    fir += ' L' + w + ' ' + (y + 3) + ' L' + w * 0.36 + ' ' + y;
  }
  fir += ' L1 -14 L1 3 L0 3Z';
  return (
    <svg
      className="landscape"
      aria-hidden="true"
      viewBox="0 0 1440 420"
      preserveAspectRatio="none"
    >
      <defs>
        <g id="fir">
          <path d={fir} />
          <path d={fir} transform="scale(-1 1)" />
        </g>
        <linearGradient id="lake" x2="0" y2="1">
          <stop stopColor="var(--water)" />
          <stop offset="1" stopColor="var(--shore)" />
        </linearGradient>
        <linearGradient id="haze" x2="0" y2="1">
          <stop stopColor="var(--ridge)" />
          <stop offset="1" stopColor="var(--mist)" />
        </linearGradient>
        <linearGradient id="glow">
          <stop stopColor="var(--peach)" stopOpacity="0" />
          <stop offset=".72" stopColor="var(--peach)" stopOpacity=".8" />
          <stop offset="1" stopColor="var(--peach)" stopOpacity="0" />
        </linearGradient>
      </defs>
      <g fill="var(--cloud)" opacity=".88">
        <path d="M-15 73 Q25 55 74 62 Q120 32 162 65 Q185 51 220 71 L343 78 Q180 84 -15 78Z" />
        <path d="M1100 73 Q1138 64 1188 65 Q1220 45 1242 55 Q1294 5 1357 45 Q1384 29 1450 23 V78Z" />
        <path d="M218 139 Q274 132 302 135 Q339 110 371 137 L484 142Z M926 152 L1002 144 Q1025 129 1060 143 L1178 152Z" />
      </g>
      <circle cx="1088" cy="202" r="51" fill="var(--sun)" />
      <path
        fill="url(#glow)"
        d="M804 197H1250L924 201ZM970 213H1290L1020 216Z"
      />
      <g
        stroke="var(--birds)"
        strokeWidth="2.3"
        strokeLinecap="round"
        fill="none"
      >
        <path d="M240 49q7-2 12 4 3-8 12-8 M279 65q5-1 8 3 2-6 10-7 M309 27q7 1 10 6 5-7 12-6" />
      </g>
      {ridge(
        [
          [0, 123],
          [118, 100],
          [175, 136],
          [223, 128],
          [331, 184],
          [390, 177],
          [459, 205],
          [569, 230],
          [630, 252],
          [691, 240],
          [745, 250],
          [894, 199],
          [946, 205],
          [1002, 189],
          [1086, 226],
          [1168, 175],
          [1280, 148],
          [1440, 76],
        ],
        'var(--far)',
        1.4,
      )}
      {ridge(
        [
          [0, 72],
          [84, 103],
          [210, 173],
          [289, 177],
          [375, 219],
          [454, 212],
          [528, 246],
          [655, 270],
          [798, 256],
          [919, 225],
          [980, 237],
          [1090, 218],
          [1230, 126],
          [1273, 139],
          [1359, 92],
          [1440, 66],
        ],
        'url(#haze)',
        1.45,
      )}
      {ridge(
        [
          [0, 151],
          [69, 153],
          [155, 199],
          [264, 222],
          [331, 248],
          [434, 251],
          [490, 268],
          [628, 282],
          [754, 275],
          [823, 282],
          [975, 255],
          [1028, 258],
          [1183, 206],
          [1241, 180],
          [1330, 169],
          [1440, 131],
        ],
        'var(--mid)',
        0.7,
        16,
      )}
      <path fill="url(#lake)" d="M0 286H1440V420H0Z" />
      <path fill="url(#glow)" d="M170 285H1270V318L685 344Z" />
      {Array.from({ length: 120 }, (_, i) => {
        const x = random() * 940 + 250,
          y = random() * 130 + 287;
        return (
          <path
            key={i}
            d={`M${x} ${y}h${random() * 78 + 4}`}
            stroke="var(--cloud)"
            strokeWidth={random() * 1.8}
            opacity={random() * 0.75}
          />
        );
      })}
      {ridge(
        [
          [0, 174],
          [112, 213],
          [216, 222],
          [367, 282],
          [464, 291],
          [583, 303],
          [604, 308],
        ],
        'var(--near)',
        0.65,
        51,
        312,
      )}
      {ridge(
        [
          [893, 311],
          [964, 300],
          [1014, 300],
          [1134, 276],
          [1268, 217],
          [1320, 215],
          [1440, 155],
        ],
        'var(--near)',
        0.7,
        54,
        312,
      )}
      <path
        d="M412 302L657 312L320 319M1070 304L823 313L1200 318"
        fill="var(--near)"
      />
      <path
        d="M314 314L679 313L370 325M970 312L765 315L990 328"
        fill="var(--water)"
      />
      {ridge(
        [
          [0, 244],
          [150, 288],
          [257, 300],
          [359, 328],
          [482, 341],
          [545, 350],
          [684, 394],
          [792, 415],
          [896, 373],
          [1060, 343],
          [1136, 313],
          [1324, 282],
          [1440, 227],
        ],
        'var(--woods)',
        1.1,
        99,
      )}
      {ridge(
        [
          [0, 296],
          [140, 349],
          [266, 359],
          [390, 398],
          [525, 416],
          [624, 430],
          [820, 440],
          [963, 407],
          [1140, 376],
          [1230, 347],
          [1440, 283],
        ],
        'var(--front)',
        1.05,
        145,
      )}
      <g fill="var(--front)">
        {[
          [35, 313, 218],
          [99, 362, 177],
          [190, 389, 142],
          [1289, 358, 145],
          [1374, 327, 214],
          [1422, 324, 166],
        ].map(([x, y, h]) => (
          <use
            href="#fir"
            key={x}
            transform={`translate(${x} ${y}) scale(${h / 100})`}
          />
        ))}
      </g>
    </svg>
  );
}
const backdrop = landscape();
export function Scenery() {
  return (
    <div className="art" aria-hidden="true">
      {backdrop}
    </div>
  );
}
