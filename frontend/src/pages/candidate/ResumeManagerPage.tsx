import { useCallback, useEffect, useRef, useState, type DragEvent } from 'react';
import { Eye, FileText, Loader2, Pencil, RefreshCw, ShieldCheck, Star, Trash2, UploadCloud } from 'lucide-react';
import toast from 'react-hot-toast';
import { resumeApi } from '@/api/resumeApi';
import { ConfirmationModal } from '@/components/ConfirmationModal';
import { EmptyState } from '@/components/EmptyState';
import { SkeletonLoader } from '@/components/SkeletonLoader';
import { PdfPreviewModal } from '@/components/pipeline/PdfPreviewModal';
import { ResumeEditModal } from '@/components/pipeline/ResumeEditModal';
import type { Resume } from '@/types/pipeline';
import { parseApiError } from '@/utils/errorUtils';
import { formatFileSize, formatLocalDate } from '@/utils/pipelineFormat';

const MAX_BYTES = 5 * 1024 * 1024;

/**
 * Client-side pre-check mirroring the server rules (≤ 5MB, .pdf, %PDF- signature) for instant feedback.
 * The server re-validates everything.
 */
async function precheckPdf(file: File): Promise<string | null> {
  if (!file.name.toLowerCase().endsWith('.pdf')) return 'Only .pdf files are accepted.';
  if (file.size > MAX_BYTES) return `The PDF is ${formatFileSize(file.size)}; the limit is 5 MB.`;
  if (file.size === 0) return 'The file is empty.';
  const header = new Uint8Array(await file.slice(0, 5).arrayBuffer());
  const signature = String.fromCharCode(...header);
  return signature === '%PDF-' ? null : 'This file is not a real PDF (missing %PDF- signature).';
}

/**
 * Resume Manager: drag-and-drop PDF upload with automatic skill detection, inline preview, skill editing,
 * default resume selection, re-parsing, and soft delete.
 */
export function ResumeManagerPage() {
  const [resumes, setResumes] = useState<Resume[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [file, setFile] = useState<File | null>(null);
  const [fileError, setFileError] = useState<string | null>(null);
  const [title, setTitle] = useState('');
  const [years, setYears] = useState('');
  const [uploading, setUploading] = useState(false);
  const [progress, setProgress] = useState(0);
  const [dragging, setDragging] = useState(false);
  const [preview, setPreview] = useState<Resume | null>(null);
  const [editing, setEditing] = useState<Resume | null>(null);
  const [deleting, setDeleting] = useState<Resume | null>(null);
  const [busyId, setBusyId] = useState<number | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  const load = useCallback(async () => {
    try {
      setResumes(await resumeApi.listMine());
      setLoadError(null);
    } catch (err) {
      setLoadError(parseApiError(err, 'Could not load your resumes.').message);
      setResumes([]);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const chooseFile = async (selected: File | undefined) => {
    if (!selected) return;
    const problem = await precheckPdf(selected);
    setFileError(problem);
    setFile(problem ? null : selected);
    if (!problem && !title) setTitle(selected.name.replace(/\.pdf$/i, ''));
  };

  const onDrop = (event: DragEvent<HTMLLabelElement>) => {
    event.preventDefault();
    setDragging(false);
    void chooseFile(event.dataTransfer.files?.[0]);
  };

  const upload = async () => {
    if (!file) return;
    setUploading(true);
    setProgress(0);
    try {
      const yearsNumber = years === '' ? undefined : Number(years);
      const result = await resumeApi.upload({ file, title: title.trim() || undefined, yearsOfExperience: yearsNumber }, setProgress);
      toast.success(
        result.detectedSkills.length > 0
          ? `Uploaded. Detected ${result.detectedSkills.length} skills: ${result.detectedSkills.slice(0, 5).join(', ')}${result.detectedSkills.length > 5 ? '…' : ''}`
          : 'Uploaded. No known skills were detected — add them manually.',
        { duration: 6000 },
      );
      setFile(null);
      setTitle('');
      setYears('');
      if (inputRef.current) inputRef.current.value = '';
      await load();
    } catch (err) {
      setFileError(parseApiError(err, 'The resume could not be uploaded.').message);
    } finally {
      setUploading(false);
    }
  };

  const runAction = async (resume: Resume, action: () => Promise<unknown>, success: string) => {
    setBusyId(resume.id);
    try {
      await action();
      toast.success(success);
      await load();
    } catch (err) {
      toast.error(parseApiError(err).message);
    } finally {
      setBusyId(null);
    }
  };

  const confirmDelete = async () => {
    if (!deleting) return;
    const target = deleting;
    await runAction(target, () => resumeApi.remove(target.id), 'Resume deleted.');
    setDeleting(null);
  };

  return (
    <div className="space-y-6">
      <header>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">Resume Manager</h1>
        <p className="mt-1 text-sm text-slate-600">Upload a PDF CV — JobFit reads it and detects your skills automatically.</p>
      </header>

      <section className="card p-5 sm:p-6" aria-labelledby="upload-heading">
        <h2 id="upload-heading" className="text-base font-bold text-slate-900">Upload a new resume</h2>
        <div className="mt-4 grid gap-4 lg:grid-cols-[1.4fr_1fr]">
          <label
            onDragOver={(e) => {
              e.preventDefault();
              setDragging(true);
            }}
            onDragLeave={() => setDragging(false)}
            onDrop={onDrop}
            className={`flex cursor-pointer flex-col items-center justify-center rounded-xl border-2 border-dashed px-4 py-8 text-center transition-colors ${
              dragging ? 'border-brand-600 bg-brand-50' : fileError ? 'border-red-300 bg-red-50/40' : 'border-slate-300 hover:border-brand-400 hover:bg-surface-muted'
            }`}
          >
            <UploadCloud className="h-9 w-9 text-brand-600" aria-hidden="true" />
            {file ? (
              <span className="mt-2 text-sm font-semibold text-slate-900">
                {file.name} <span className="font-normal text-slate-500">({formatFileSize(file.size)})</span>
              </span>
            ) : (
              <span className="mt-2 text-sm font-semibold text-slate-900">Drop your PDF here or click to browse</span>
            )}
            <span className="mt-1 text-xs text-slate-500">PDF only · max 5 MB</span>
            <input
              ref={inputRef}
              type="file"
              accept="application/pdf,.pdf"
              className="sr-only"
              onChange={(e) => void chooseFile(e.target.files?.[0])}
              disabled={uploading}
            />
          </label>

          <div className="space-y-3">
            <div>
              <label htmlFor="up-title" className="label-field">Resume title</label>
              <input id="up-title" className="input-field" maxLength={200} placeholder="e.g. Backend Java Developer" value={title} onChange={(e) => setTitle(e.target.value)} disabled={uploading} />
            </div>
            <div>
              <label htmlFor="up-years" className="label-field">Years of experience</label>
              <input id="up-years" type="number" min={0} max={60} className="input-field" placeholder="0" value={years} onChange={(e) => setYears(e.target.value)} disabled={uploading} />
            </div>
            <button type="button" className="btn-primary w-full" onClick={upload} disabled={!file || uploading}>
              {uploading ? <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" /> : <UploadCloud className="h-4 w-4" aria-hidden="true" />}
              {uploading ? `Uploading & parsing… ${progress}%` : 'Upload & Detect Skills'}
            </button>
          </div>
        </div>
        {fileError && (
          <p role="alert" className="mt-3 rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm font-medium text-red-800">{fileError}</p>
        )}
        <p className="mt-3 flex items-center gap-1.5 text-xs text-slate-500">
          <ShieldCheck className="h-3.5 w-3.5 text-accent-600" aria-hidden="true" />
          Files are checked for size, type, and a real PDF signature before they are stored.
        </p>
      </section>

      <section aria-labelledby="list-heading">
        <h2 id="list-heading" className="mb-3 text-base font-bold text-slate-900">
          My resumes {resumes && resumes.length > 0 && <span className="font-normal text-slate-500">({resumes.length}/10)</span>}
        </h2>
        {loadError && <p role="alert" className="mb-3 text-sm font-medium text-red-700">{loadError}</p>}
        {resumes === null ? (
          <SkeletonLoader variant="cards" rows={2} />
        ) : resumes.length === 0 ? (
          <EmptyState
            title="No resumes yet"
            description="Upload your first PDF CV above. It becomes your default resume for one-click applications."
            icon={<FileText className="h-6 w-6" aria-hidden="true" />}
          />
        ) : (
          <div className="grid gap-4 md:grid-cols-2">
            {resumes.map((resume) => (
              <article key={resume.id} className={`card flex flex-col p-5 ${resume.isDefault ? 'ring-2 ring-accent-500' : ''}`}>
                <div className="flex items-start justify-between gap-3">
                  <div className="min-w-0">
                    <h3 className="truncate text-base font-bold text-slate-900">{resume.title}</h3>
                    <p className="truncate text-xs text-slate-500">
                      {resume.fileName ?? 'No file'} · {resume.yearsOfExperience} yrs · updated {formatLocalDate(resume.updatedAt)}
                    </p>
                  </div>
                  {resume.isDefault && (
                    <span className="inline-flex shrink-0 items-center gap-1 rounded-full border border-accent-200 bg-accent-50 px-2 py-0.5 text-xs font-semibold text-accent-800">
                      <Star className="h-3 w-3 fill-current" aria-hidden="true" /> Default
                    </span>
                  )}
                </div>

                <div className="mt-3 flex min-h-[28px] flex-wrap gap-1.5">
                  {resume.skills.length === 0 ? (
                    <span className="text-xs text-slate-500">No skills detected yet.</span>
                  ) : (
                    resume.skills.map((s) => (
                      <span key={s.skillId} className="rounded-full border border-brand-200 bg-brand-50 px-2 py-0.5 text-xs font-medium text-brand-800" title={`Proficiency ${s.proficiencyLevel}/5`}>
                        {s.name}
                      </span>
                    ))
                  )}
                </div>

                {resume.parsedTextPreview && (
                  <details className="mt-3 text-xs text-slate-600">
                    <summary className="cursor-pointer font-semibold text-slate-700">Extracted text ({resume.parsedTextLength.toLocaleString()} chars)</summary>
                    <p className="mt-1 max-h-32 overflow-y-auto whitespace-pre-line rounded-lg bg-surface-muted p-2">{resume.parsedTextPreview}</p>
                  </details>
                )}

                <div className="mt-4 flex flex-wrap gap-2 border-t border-surface-border pt-3">
                  {resume.hasFile && (
                    <button type="button" className="btn-secondary min-h-[36px] px-3 py-1.5 text-xs" onClick={() => setPreview(resume)}>
                      <Eye className="h-3.5 w-3.5" aria-hidden="true" /> Preview
                    </button>
                  )}
                  <button type="button" className="btn-secondary min-h-[36px] px-3 py-1.5 text-xs" onClick={() => setEditing(resume)}>
                    <Pencil className="h-3.5 w-3.5" aria-hidden="true" /> Edit
                  </button>
                  {resume.parsedTextLength > 0 && (
                    <button type="button" className="btn-secondary min-h-[36px] px-3 py-1.5 text-xs" disabled={busyId === resume.id}
                      onClick={() => void runAction(resume, () => resumeApi.reparse(resume.id), 'Skills re-detected from the PDF.')}>
                      <RefreshCw className="h-3.5 w-3.5" aria-hidden="true" /> Re-parse
                    </button>
                  )}
                  {!resume.isDefault && (
                    <button type="button" className="btn-secondary min-h-[36px] px-3 py-1.5 text-xs" disabled={busyId === resume.id}
                      onClick={() => void runAction(resume, () => resumeApi.setDefault(resume.id), 'Default resume updated.')}>
                      <Star className="h-3.5 w-3.5" aria-hidden="true" /> Set default
                    </button>
                  )}
                  <button type="button" className="ml-auto min-h-[36px] rounded-lg px-3 py-1.5 text-xs font-semibold text-red-700 hover:bg-red-50" onClick={() => setDeleting(resume)}>
                    <Trash2 className="mr-1 inline h-3.5 w-3.5" aria-hidden="true" /> Delete
                  </button>
                </div>
              </article>
            ))}
          </div>
        )}
      </section>

      <PdfPreviewModal resumeId={preview?.id ?? null} title={preview?.title ?? ''} fileName={preview?.fileName} onClose={() => setPreview(null)} />
      <ResumeEditModal resume={editing} onClose={() => setEditing(null)} onSaved={() => void load()} />
      <ConfirmationModal
        open={deleting !== null}
        title="Delete this resume?"
        description={`"${deleting?.title ?? ''}" will be removed from your list. Resumes attached to an application in progress cannot be deleted.`}
        confirmLabel="Delete resume"
        isLoading={busyId === deleting?.id}
        onConfirm={confirmDelete}
        onCancel={() => setDeleting(null)}
      />
    </div>
  );
}
