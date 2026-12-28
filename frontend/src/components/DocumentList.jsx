import { useEffect, useState } from 'react'
import { download } from '../api/client.js'
import { fileSize, label } from '../lib/format.js'
import { Button, Dialog, ErrorNote, Spinner } from './ui.jsx'

/** The files of one KYC submission, each with a preview. */
export function DocumentList({ submission }) {
  const [open, setOpen] = useState(null)
  return (
    <>
      <ul className="list">
        {submission.documents.map((file) => (
          <li key={file.id}>
            <div>
              <strong>{label(file.type)}</strong>
              <div className="muted wrap-anywhere">{file.fileName}, {fileSize(file.sizeBytes)}</div>
            </div>
            <Button variant="secondary" aria-label={`View ${label(file.type)}`} onClick={() => setOpen(file)}>View</Button>
          </li>
        ))}
      </ul>
      {open && <Preview path={`/kyc/submissions/${submission.id}/documents/${open.id}`} file={open} onClose={() => setOpen(null)} />}
    </>
  )
}

function Preview({ path, file, onClose }) {
  const [state, setState] = useState({ url: null, error: null })
  useEffect(() => {
    let url = null
    let closed = false
    download(path).then((blob) => {
      if (closed) return
      url = URL.createObjectURL(blob)
      setState({ url, error: null })
    }, (error) => !closed && setState({ url: null, error }))
    return () => {
      closed = true
      if (url) URL.revokeObjectURL(url) // frees the file's memory
    }
  }, [path])

  return (
    <Dialog wide title={label(file.type)} onClose={onClose}>
      {state.error && <ErrorNote>{state.error.message}</ErrorNote>}
      {!state.url && !state.error && <Spinner />}
      {state.url && (
        <div className="stack">
          {file.contentType === 'application/pdf'
            ? <iframe className="document-view" src={state.url} title={file.fileName} />
            : <img className="document-view" src={state.url} alt={label(file.type)} />}
          <div><a className="button secondary" href={state.url} download={file.fileName}>Download</a></div>
        </div>
      )}
    </Dialog>
  )
}
