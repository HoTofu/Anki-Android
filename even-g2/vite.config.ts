// SPDX-License-Identifier: GPL-3.0-or-later
import { defineConfig } from 'vite'

// relative asset paths, as the packaged app isn't served from a domain root
// es2022 for the top-level await in main.ts
export default defineConfig({ base: './', build: { target: 'es2022' } })
