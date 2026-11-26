export const DURATION: number
export const DISSOLVE_START: number
export const DISSOLVE_END: number
export const GLYPHS: string
export const COLORS: string[]
export const CORE_COLORS: string[]
export type AsciiCell = { col: number; row: number; level: number; alpha: number; core?: boolean }
export function makeAsciiFrame(ms: number, cols: number, rows: number, reduced?: boolean): AsciiCell[]
