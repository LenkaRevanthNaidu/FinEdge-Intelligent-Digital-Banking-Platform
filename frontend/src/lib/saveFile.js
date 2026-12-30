import { download } from '../api/client.js'

/**
 * A plain link cannot send the access token. So the page loads the file itself, puts it behind a
 * temporary address in the browser's memory, and clicks a link to that address.
 */
export async function saveFile(path, name) {
  const url = URL.createObjectURL(await download(path))
  const link = document.createElement('a')
  link.href = url
  link.download = name
  link.click()
  setTimeout(() => URL.revokeObjectURL(url), 60_000) // not at once: some browsers start the download a moment later
}
