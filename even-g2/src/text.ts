// SPDX-License-Identifier: GPL-3.0-or-later

/**
 * Splits card text into screen-sized pages. The G2 font is proportional, so the limits are
 * deliberately conservative estimates for the 576px wide display.
 */
export const COLUMNS = 40
export const ROWS = 7

/** East Asian wide characters take about two columns */
const WIDE = /[\u1100-\u115f\u2e80-\ua4cf\uac00-\ud7a3\uf900-\ufaff\ufe30-\ufe4f\uff00-\uff60\uffe0-\uffe6]/

export const width = (text: string): number =>
  [...text].reduce((sum, char) => sum + (WIDE.test(char) || char.codePointAt(0)! > 0xffff ? 2 : 1), 0)

export function wrap(text: string, columns = COLUMNS): string[] {
  const lines: string[] = []
  for (const paragraph of text.split('\n')) {
    let line = ''
    for (const word of paragraph.split(' ').filter(Boolean)) {
      const joined = line ? `${line} ${word}` : word
      if (width(joined) <= columns) {
        line = joined
        continue
      }
      if (line) lines.push(line)
      line = ''
      // a word longer than a line, or text written without spaces
      for (const char of word) {
        if (width(line + char) > columns) {
          lines.push(line)
          line = ''
        }
        line += char
      }
    }
    lines.push(line)
  }
  return lines
}

export function paginate(text: string, rows = ROWS, columns = COLUMNS): string[] {
  const lines = wrap(text, columns)
  const pages: string[] = []
  for (let i = 0; i < lines.length; i += rows) pages.push(lines.slice(i, i + rows).join('\n'))
  return pages
}

/** The end of `name`, which distinguishes subdecks, if all of it takes more than `columns`. */
export function shorten(name: string, columns: number): string {
  if (width(name) <= columns) return name
  const chars = [...name]
  let tail = ''
  while (chars.length && width(chars.at(-1)! + tail) <= columns - 1) tail = chars.pop()! + tail
  return `…${tail}`
}
