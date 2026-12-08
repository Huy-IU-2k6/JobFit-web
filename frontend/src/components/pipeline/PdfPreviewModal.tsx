import { useEffect, useState } from 'react';
import { AlertTriangle, Download, Loader2 } from 'lucide-react';
import { resumeApi } from '@/api/resumeApi';
import { parseApiError } from '@/utils/errorUtils';
import { Modal } from './Modal';

interface PdfPreviewModalProps {
  resumeId: number | null;
  title: string;
  fileName?: string | null;
  onClose: () => void;
}

/**
 * Inline PDF preview. The file is fetched with the JWT header and rendered from a short-lived blob URL,
 * which is revoked when the dialog closes.
 */
export function PdfPreviewModal({ resumeId, title, fileName, onClose }: PdfPreviewModalProps) {
  const [url, setUrl] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (resumeId === null) return undefined;
    let objectUrl: string | null = null;
    let active = true;
    setUrl(null);
    setError(null);
    resumeApi
      .fetchFile(resumeId)
      .then((blob) => {
        if (!active) return;
        objectUrl = URL.createObjectURL(new Blob([blob], { type: 'application/pdf' }));
        setUrl(objectUrl);
      })
      .catch((err) => {
        if (active) {
          const parsed = parseApiError(err, 'The PDF could not be loaded.');
          setError(parsed.status === 404 ? 'The PDF file for this resume is not available.' : parsed.message);
        }
      });
    return () => {
      active = false;
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [resumeId]);

  return (
    <Modal
      open={resumeId !== null}
      title="Resume Preview"
      subtitle={title}
      onClose={onClose}
      size="xl"
      footer={
        url ? (
          <a href={url} download={fileName ?? 'resume.pdf'} className="btn-secondary">
            <Download className="h-4 w-4" aria-hidden="true" />
            Download PDF
          </a>
        ) : undefined
      }
    >
      {error ? (
        <div className="flex items-center gap-3 rounded-lg border border-amber-200 bg-amber-50 p-4 text-sm text-amber-900">
          <AlertTriangle className="h-5 w-5 shrink-0" aria-hidden="true" />
          {error}
        </div>
      ) : url ? (
        <iframe src={url} title={`PDF preview of ${title}`} className="h-[70vh] w-full rounded-lg border border-surface-border" />
      ) : (
        <div className="flex h-64 items-center justify-center gap-2 text-sm text-slate-600">
          <Loader2 className="h-5 w-5 animate-spin" aria-hidden="true" />
          Loading PDF…
        </div>
      )}
    </Modal>
  );
}
