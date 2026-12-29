const PATHS = {
  home: 'M3 11l9-8 9 8v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z',
  accounts: 'M3 7h18v12H3zM3 11h18M7 15h4',
  add: 'M12 8v8M8 12h8M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z',
  transfer: 'M4 8h15l-4-4M20 16H5l4 4',
  people: 'M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM2 21v-1a7 7 0 0 1 14 0v1M16 3.5a4 4 0 0 1 0 7M18.5 14a7 7 0 0 1 3.5 6v1',
  history: 'M4 6h16M4 12h16M4 18h10',
  loan: 'M7 4h11M7 9h11M7 4h3a4.5 4.5 0 0 1 0 9.5H7l8 6.5',
  calculator: 'M5 3h14v18H5zM8 7h8M8 12h.01M12 12h.01M16 12h.01M8 16h.01M12 16h.01M16 16h.01',
  profile: 'M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4 21a8 8 0 0 1 16 0',
  shield: 'M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z',
  bot: 'M5 8h14v11H5zM12 8V4M12 4h.01M9 12.5v1M15 12.5v1M9.5 16h5M2.5 12v3M21.5 12v3',
  send: 'M4 12l16-8-6 16-3-7zM11 13l9-9',
  minimize: 'M20 10h-6V4M14 10l7-7M4 14h6v6M10 14l-7 7',
  expand: 'M14 4h6v6M20 4l-7 7M10 20H4v-6M4 20l7-7',
  check: 'M9 11l3 3 8-9M20 12v8H4V4h11',
  report: 'M4 20V4M4 20h16M9 16v-5M14 16V7M19 16v-3',
  calendar: 'M4 6h16v14H4zM4 10h16M8 3v4M16 3v4',
  bell: 'M6 17V11a6 6 0 0 1 12 0v6l2 1H4zM10 21h4',
  menu: 'M4 7h16M4 12h16M4 17h16',
  close: 'M6 6l12 12M18 6L6 18',
  logout: 'M10 4H5v16h5M14 8l4 4-4 4M18 12H9',
  in: 'M17 7L7 17M7 9v8h8',
  out: 'M7 17L17 7M9 7h8v8',
  lock: 'M6 11h12v9H6zM8.5 11V8a3.5 3.5 0 0 1 7 0v3',
  chevron: 'M9 6l6 6-6 6',
  alert: 'M12 8v5M12 16.5h.01M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18z',
}

export function Icon({ name }) {
  return (
    <svg className="icon" viewBox="0 0 24 24" aria-hidden="true"><path d={PATHS[name]} /></svg>
  )
}
