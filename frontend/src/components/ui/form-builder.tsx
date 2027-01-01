import { createPortal } from 'react-dom';
import { useEffect, useId, useLayoutEffect, useMemo, useRef, useState } from 'react';
import {
  AlignLeft,
  ArrowDown,
  ArrowUp,
  Calendar,
  CheckSquare,
  ChevronDown,
  CircleDot,
  Clock,
  Copy,
  Download,
  Undo2,
  Eye,
  FileUp,
  GitBranch,
  Hash,
  Heading,
  Link2,
  Mail,
  Pencil,
  Phone,
  Plus,
  ShieldCheck,
  SlidersHorizontal,
  Sparkles,
  Trash2,
  Type,
  Upload,
} from 'lucide-react';

export type FieldType =
  | 'SHORT_TEXT'
  | 'PARAGRAPH'
  | 'SINGLE_CHOICE'
  | 'DROPDOWN'
  | 'CHECKBOXES'
  | 'NUMBER'
  | 'EMAIL'
  | 'PHONE'
  | 'URL'
  | 'DATE'
  | 'TIME'
  | 'LINEAR_SCALE'
  | 'AGREEMENT'
  | 'FILE_UPLOAD'
  | 'SECTION';

export type ConditionOperator = 'EQUALS' | 'NOT_EQUALS' | 'CONTAINS' | 'NOT_EMPTY';

export interface Condition {
  fieldId: string;
  operator: ConditionOperator;
  value: string;
}

export interface FileConfig {
  allowedExtensions: string[];
  maxSizeMb: number;
}

export interface ScaleConfig {
  min: number;
  max: number;
  minLabel: string;
  maxLabel: string;
}

export interface FormField {
  id: string;
  type: FieldType;
  label: string;
  helpText: string;
  placeholder: string;
  required: boolean;
  options: string[];
  allowOther: boolean;
  minLength: number | null;
  maxLength: number | null;
  minNumber: number | null;
  maxNumber: number | null;
  fileConfig: FileConfig | null;
  scaleConfig: ScaleConfig | null;
  condition: Condition | null;
  pattern: string;
  patternHint: string;
}

const FIELD_TYPES: { type: FieldType; label: string; icon: typeof Type; hasOptions?: boolean }[] = [
  { type: 'SHORT_TEXT', label: 'Short text', icon: Type },
  { type: 'PARAGRAPH', label: 'Paragraph', icon: AlignLeft },
  { type: 'SINGLE_CHOICE', label: 'Multiple choice', icon: CircleDot, hasOptions: true },
  { type: 'DROPDOWN', label: 'Dropdown', icon: ChevronDown, hasOptions: true },
  { type: 'CHECKBOXES', label: 'Checkboxes', icon: CheckSquare, hasOptions: true },
  { type: 'FILE_UPLOAD', label: 'File upload', icon: FileUp },
  { type: 'AGREEMENT', label: 'Consent', icon: ShieldCheck },
  { type: 'URL', label: 'HTTPS Link', icon: Link2 },
  { type: 'NUMBER', label: 'Number', icon: Hash },
  { type: 'EMAIL', label: 'Email', icon: Mail },
  { type: 'PHONE', label: 'Phone', icon: Phone },
  { type: 'DATE', label: 'Date', icon: Calendar },
  { type: 'TIME', label: 'Time', icon: Clock },
  { type: 'LINEAR_SCALE', label: 'Linear scale', icon: SlidersHorizontal },
  { type: 'SECTION', label: 'Section header', icon: Heading },
];

const FILE_EXTENSIONS = ['pdf', 'ppt', 'pptx', 'doc', 'docx', 'png', 'jpg', 'jpeg', 'webp', 'zip', 'csv', 'txt', 'mp3', 'wav', 'mp4', 'xlsx'];

const REGEX_PRESETS: { label: string; pattern: string; hint: string }[] = [
  { label: 'No pattern check', pattern: '', hint: '' },
  { label: 'College Roll / ID (e.g. 22CS045)', pattern: '^[A-Za-z0-9_\\-]{4,24}$', hint: 'Use 4–24 letters, digits, hyphens, or underscores.' },
  { label: 'GitHub username (@handle or handle)', pattern: '^@?[A-Za-z0-9\\-]{1,39}$', hint: 'Enter a valid GitHub handle (1–39 characters).' },
  { label: 'Letters & spaces only', pattern: '^[A-Za-z ]+$', hint: 'Use alphabetic characters and spaces only.' },
];

const PRESET_LABELS: Record<string, string> = {
  hackathon_registration: 'Hackathon Intake',
  hackathon_team: 'Round 1 Idea Screening',
  hackathon_submission: 'Final Evaluation Deliverables',
  campus_pitch: 'Pitch / Case Competition',
  campus_sports: 'Sports / Tournament',
  campus_workshop: 'Workshop Pre-Survey',
};

function makeId() {
  return 'f_' + Math.random().toString(36).slice(2, 8);
}

function defaultField(type: FieldType): FormField {
  const hasOpts = type === 'SINGLE_CHOICE' || type === 'DROPDOWN' || type === 'CHECKBOXES';
  return {
    id: makeId(),
    type,
    label:
      type === 'SECTION'
        ? 'New Section'
        : type === 'FILE_UPLOAD'
          ? 'Upload Presentation Deck (PPT / PDF)'
          : type === 'AGREEMENT'
            ? 'I confirm all submitted work follows the event code of conduct'
            : 'Untitled question',
    helpText: '',
    placeholder: '',
    required: type !== 'SECTION',
    options: hasOpts ? ['Option 1', 'Option 2'] : [],
    allowOther: false,
    minLength: null,
    maxLength: null,
    minNumber: null,
    maxNumber: null,
    fileConfig: type === 'FILE_UPLOAD' ? { allowedExtensions: ['pdf', 'ppt', 'pptx'], maxSizeMb: 15 } : null,
    scaleConfig: type === 'LINEAR_SCALE' ? { min: 1, max: 5, minLabel: 'Low', maxLabel: 'High' } : null,
    condition: null,
    pattern: '',
    patternHint: '',
  };
}

function normalizeFields(raw: unknown): FormField[] {
  if (!Array.isArray(raw)) return [];
  return raw.map((item: Partial<FormField>) => {
    const type: FieldType = item.type ?? 'SHORT_TEXT';
    const hasOpts = type === 'SINGLE_CHOICE' || type === 'DROPDOWN' || type === 'CHECKBOXES';
    return {
      id: item.id || makeId(),
      type,
      label: item.label || 'Untitled question',
      helpText: item.helpText || '',
      placeholder: item.placeholder || '',
      required: type === 'SECTION' ? false : Boolean(item.required),
      options: hasOpts ? (Array.isArray(item.options) && item.options.length ? item.options : ['Option 1']) : [],
      allowOther: (type === 'SINGLE_CHOICE' || type === 'CHECKBOXES') && Boolean(item.allowOther),
      minLength: item.minLength ?? null,
      maxLength: item.maxLength ?? null,
      minNumber: item.minNumber ?? null,
      maxNumber: item.maxNumber ?? null,
      fileConfig:
        type === 'FILE_UPLOAD'
          ? item.fileConfig ?? { allowedExtensions: ['pdf', 'ppt', 'pptx'], maxSizeMb: 15 }
          : null,
      scaleConfig:
        type === 'LINEAR_SCALE'
          ? item.scaleConfig ?? { min: 1, max: 5, minLabel: 'Low', maxLabel: 'High' }
          : null,
      condition: item.condition && item.condition.fieldId ? item.condition : null,
      pattern: item.pattern || '',
      patternHint: item.patternHint || '',
    };
  });
}

const maxFields = 40;

function schemaIssue(fields: FormField[]): string {
  if (fields.length > maxFields) return 'Use at most 40 fields per form.';
  const byId = new Map(fields.map(f => [f.id, f]));
  if (fields.length !== byId.size) return 'Each question needs a unique ID.';
  for (const [index, field] of fields.entries()) {
    const question = 'Field ' + (index + 1);
    if (!/^[a-zA-Z0-9_-]{1,48}$/.test(field.id)) return question + ' needs a valid ID.';
    if (!field.label.trim() || field.label.length > 160) return question + ' needs a title of 1–160 characters.';
    if ((field.allowOther && byId.has('other_' + field.id)) || (field.fileConfig && byId.has('keep_' + field.id))) {
      return question + ' has an ID that conflicts with another question.';
    }
    const options = field.options.map(o => o.trim());
    if (options.length > 30 || options.some(o => !o || o.length > 120 || o === '__other__')
        || new Set(options).size !== options.length) {
      return question + ' needs distinct, non-empty options (up to 30).';
    }
    const limit = field.type === 'CHECKBOXES' ? options.length + Number(field.allowOther)
      : field.maxLength ?? (field.type === 'PARAGRAPH' ? 2000 : 240);
    if (field.minLength != null && (field.minLength > Math.min(limit, field.maxLength ?? 4000)
        || field.minLength < 0 || !Number.isInteger(field.minLength))) {
      return question + ' has an invalid minimum. Check the maximum and available options.';
    }
    if (field.maxLength != null && (!Number.isInteger(field.maxLength) || field.maxLength < 1 || field.maxLength > 4000)) {
      return question + ' needs a maximum between 1 and 4000.';
    }
    if (field.minNumber != null && field.maxNumber != null && field.minNumber > field.maxNumber) {
      return question + ' has a minimum above its maximum.';
    }
    const seen = new Set([field.id]);
    let condition = field.condition;
    while (condition) {
      const parent = byId.get(condition.fieldId);
      if (!parent || parent.type === 'SECTION' || seen.has(parent.id)) {
        return question + ' has a missing or circular dependency.';
      }
      if (condition.operator !== 'NOT_EMPTY' && !condition.value.trim()) return question + ' needs a condition value.';
      if (parent.options.length && !parent.allowOther && ['EQUALS', 'NOT_EQUALS'].includes(condition.operator)
          && !parent.options.some(o => o.trim().toLowerCase() === condition!.value.trim().toLowerCase())) {
        return question + ' refers to a removed option. Choose another value.';
      }
      seen.add(parent.id);
      condition = parent.condition;
    }
  }
  return '';
}

// Validate imported shapes before rendering nested controls or replacing the current draft.
function parseImport(text: string) {
  const raw: unknown = JSON.parse(text);
  if (!Array.isArray(raw) || raw.length > maxFields) throw Error('Use a JSON array with at most 40 questions.');
  for (const f of raw) {
    if (!f || !FIELD_TYPES.some(t => t.type === f.type)
        || typeof f.label !== 'string' || !f.label.trim()
        || ['id', 'helpText', 'placeholder', 'pattern', 'patternHint'].some(k => f[k] != null && typeof f[k] !== 'string')
        || ['required', 'allowOther'].some(k => f[k] != null && typeof f[k] !== 'boolean')
        || ['minLength', 'maxLength', 'minNumber', 'maxNumber'].some(k => f[k] != null && !Number.isFinite(f[k]))) {
      throw Error('Check the question types, labels and limits.');
    }
    if (FIELD_TYPES.find(t => t.type === f.type)?.hasOptions &&
        (!Array.isArray(f.options) || !f.options.length || f.options.some((o: unknown) => typeof o !== 'string'))) {
      throw Error('Choice fields need a list of options.');
    }
    const file = f.fileConfig;
    if (file != null && (!Array.isArray(file.allowedExtensions) || !file.allowedExtensions.length
        || file.allowedExtensions.some((ext: string) => !FILE_EXTENSIONS.includes(ext))
        || !Number.isInteger(file.maxSizeMb) || file.maxSizeMb < 1 || file.maxSizeMb > 25)) {
      throw Error('Check the allowed file types and size (1–25 MB).');
    }
    const scale = f.scaleConfig;
    if (scale != null && (![0, 1].includes(scale.min) || !Number.isInteger(scale.max)
        || scale.max <= scale.min || scale.max > 10 || typeof scale.minLabel !== 'string' || typeof scale.maxLabel !== 'string')) {
      throw Error('Check the scale labels and range.');
    }
    const condition = f.condition;
    if (condition != null && (!condition.fieldId || typeof condition.value !== 'string'
        || !['NOT_EMPTY', 'EQUALS', 'NOT_EQUALS', 'CONTAINS'].includes(condition.operator))) {
      throw Error('Check the conditional rules.');
    }
  }
  const fields = normalizeFields(raw);
  const error = schemaIssue(fields);
  if (error) throw Error(error);
  return fields;
}

export function FormBuilder({
  schemaInput,
  presetsJson,
  defaultPreset,
  legacyQuestionSelector,
}: {
  schemaInput: HTMLInputElement;
  presetsJson: string;
  defaultPreset?: string;
  legacyQuestionSelector?: string;
}) {
  const uid = useId();
  const [fields, setFields] = useState<FormField[]>(() => {
    try {
      return normalizeFields(JSON.parse(schemaInput.value || '[]'));
    } catch {
      return [];
    }
  });
  const [previewMode, setPreviewMode] = useState(false);
  const [undo, setUndo] = useState<FormField[] | null>(null);
  const serialized = useMemo(() => JSON.stringify(fields), [fields]);
  const original = useRef(serialized);
  const pendingFocus = useRef<string | null>(null);
  const shell = useRef<HTMLDivElement>(null);
  const issue = useMemo(() => schemaIssue(fields), [fields]);
  const dirty = serialized !== original.current;
  const [selectedPreset, setSelectedPreset] = useState(defaultPreset || '');
  const [ioOpen, setIoOpen] = useState(false);
  const [ioText, setIoText] = useState('');
  const [ioStatus, setIoStatus] = useState('');

  const presets = useMemo<Record<string, FormField[]>>(() => {
    try {
      const parsed = JSON.parse(presetsJson || '{}');
      const out: Record<string, FormField[]> = {};
      for (const [k, v] of Object.entries(parsed)) {
        out[k] = normalizeFields(v);
      }
      return out;
    } catch {
      return {};
    }
  }, [presetsJson]);

  useLayoutEffect(() => {
    schemaInput.value = serialized;
    if (legacyQuestionSelector) {
      const legacyInput = document.querySelector<HTMLInputElement>(legacyQuestionSelector);
      if (legacyInput) legacyInput.disabled = fields.length > 0;
    }
    if (pendingFocus.current) {
      const card = shell.current?.querySelector<HTMLElement>('[data-question="' + pendingFocus.current + '"]');
      const input = card?.querySelector<HTMLInputElement>('.fb-card-body input');
      input?.focus();
      input?.select();
      pendingFocus.current = null;
    }
  }, [fields, serialized, schemaInput, legacyQuestionSelector]);

  useEffect(() => {
    if (!dirty) return;
    const form = schemaInput.form!;
    function warn(event: BeforeUnloadEvent) {
      event.preventDefault();
      event.returnValue = true;
    }
    const saved = () => window.removeEventListener('beforeunload', warn);
    window.addEventListener('beforeunload', warn);
    form.addEventListener('invictus:saved', saved);
    return () => {
      saved();
      form.removeEventListener('invictus:saved', saved);
    };
  }, [dirty, schemaInput]);

  useEffect(() => {
    const form = schemaInput.form!;
    function validate(event: SubmitEvent) {
      if (!issue) return;
      event.preventDefault();
      shell.current?.querySelector<HTMLElement>('.fb-issue')?.focus();
    }
    form.addEventListener('submit', validate, true);
    return () => form.removeEventListener('submit', validate, true);
  }, [issue, schemaInput]);

  function addField(type: FieldType) {
    const field = defaultField(type);
    pendingFocus.current = field.id;
    setUndo(null);
    setFields(prev => [...prev, field]);
    setPreviewMode(false);
  }

  function updateField(index: number, patch: Partial<FormField>) {
    setUndo(null);
    setFields(prev => prev.map((f, i) => {
      if (i === index) return { ...f, ...patch };
      if (patch.options && f.condition?.fieldId === prev[index].id && patch.options.length === prev[index].options.length) {
        const option = prev[index].options.indexOf(f.condition.value);
        if (option >= 0 && f.condition.operator !== 'CONTAINS') {
          return { ...f, condition: { ...f.condition, value: patch.options[option] } };
        }
      }
      return f;
    }));
  }

  function switchType(index: number, nextType: FieldType) {
    setUndo(fields);
    setFields(prev =>
      prev.map((f, i) => {
        if (i !== index) return nextType === 'SECTION' && f.condition?.fieldId === prev[index].id
          ? { ...f, condition: null } : f;
        const hasOpts = nextType === 'SINGLE_CHOICE' || nextType === 'DROPDOWN' || nextType === 'CHECKBOXES';
        return {
          ...f,
          type: nextType,
          minLength: null, maxLength: null, minNumber: null, maxNumber: null,
          required: nextType === 'SECTION' ? false : f.required,
          options: hasOpts ? (f.options.length ? f.options : ['Option 1', 'Option 2']) : [],
          allowOther: nextType === 'SINGLE_CHOICE' || nextType === 'CHECKBOXES' ? f.allowOther : false,
          fileConfig:
            nextType === 'FILE_UPLOAD'
              ? f.fileConfig ?? { allowedExtensions: ['pdf', 'ppt', 'pptx'], maxSizeMb: 15 }
              : null,
          scaleConfig:
            nextType === 'LINEAR_SCALE'
              ? f.scaleConfig ?? { min: 1, max: 5, minLabel: 'Low', maxLabel: 'High' }
              : null,
          pattern: nextType === 'SHORT_TEXT' ? f.pattern : '',
          patternHint: nextType === 'SHORT_TEXT' ? f.patternHint : '',
        };
      }),
    );
  }

  function moveField(index: number, delta: number) {
    const next = index + delta;
    if (next < 0 || next >= fields.length) return;
    setUndo(fields);
    setFields(prev => {
      const copy = [...prev];
      const [item] = copy.splice(index, 1);
      copy.splice(next, 0, item);
      return copy;
    });
  }

  function duplicateField(index: number) {
    setUndo(fields);
    setFields(prev => {
      const source = prev[index];
      const clone: FormField = {
        ...structuredClone(source),
        id: makeId(),
        label: source.label.slice(0, 153) + ' (Copy)',
      };
      const copy = [...prev];
      copy.splice(index + 1, 0, clone);
      return copy;
    });
  }

  function removeField(index: number) {
    setUndo(fields);
    setFields(prev => {
      const removedId = prev[index].id;
      return prev
        .filter((_, i) => i !== index)
        .map(f => (f.condition?.fieldId === removedId ? { ...f, condition: null } : f));
    });
  }

  function applyPreset(replace: boolean) {
    const template = presets[selectedPreset];
    if (!template?.length) return;
    const cloned = template.map(f => ({ ...structuredClone(f), id: f.id + '_' + Math.random().toString(36).slice(2, 5) }));
    const idMap = new Map<string, string>();
    template.forEach((orig, idx) => idMap.set(orig.id, cloned[idx].id));
    for (const item of cloned) {
      if (item.condition?.fieldId && idMap.has(item.condition.fieldId)) {
        item.condition = { ...item.condition, fieldId: idMap.get(item.condition.fieldId)! };
      }
    }
    setUndo(fields);
    setFields(prev => (replace ? cloned : [...prev, ...cloned]));
    setPreviewMode(false);
  }

  function exportSchemaJson() {
    const out = JSON.stringify(fields, null, 2);
    setIoText(out);
    setIoOpen(true);
    navigator.clipboard?.writeText(out).then(
      () => setIoStatus('Form JSON copied to clipboard.'),
      () => setIoStatus('Form JSON ready below — copy it manually.'),
    );
  }

  function importSchemaJson() {
    try {
      const normalized = parseImport(ioText);
      setUndo(fields);
      setFields(normalized);
      setIoStatus(`Imported ${normalized.length} field(s). Click Save to persist.`);
      setPreviewMode(false);
    } catch (error) {
      setIoStatus(error instanceof Error ? error.message : 'Invalid JSON schema.');
    }
  }

  function toggleExtension(index: number, ext: string) {
    const field = fields[index];
    const current = field.fileConfig ?? { allowedExtensions: ['pdf', 'ppt', 'pptx'], maxSizeMb: 15 };
    const next = current.allowedExtensions.includes(ext)
      ? current.allowedExtensions.filter(x => x !== ext)
      : [...current.allowedExtensions, ext];
    updateField(index, {
      fileConfig: {
        ...current,
        allowedExtensions: next.length ? next : ['pdf'],
      },
    });
  }

  const presetKeys = Object.keys(presets);

  return (
    <div className="fb-shell" ref={shell}>
      <div className="fb-status">
        <span>{fields.length} / {maxFields} fields {dirty && ' · Unsaved changes'}</span>
        {undo && <button type="button" className="secondary btn-sm" onClick={() => {
          setFields(undo);
          setUndo(null);
          setIoStatus('');
        }}><Undo2 size={14} /> Undo</button>}
      </div>
      {issue && <p className="fb-issue alert-box" role="alert" tabIndex={-1}>{issue}</p>}
      <div className="fb-toolbar">
        <div className="fb-mode-tabs" role="group" aria-label="Form builder mode">
          <button
            type="button"
            aria-pressed={!previewMode}
            className={!previewMode ? 'btn-sm' : 'secondary btn-sm'}
            onClick={() => setPreviewMode(false)}
          >
            <Pencil size={14} aria-hidden /> Edit questions
          </button>
          <button
            type="button"
            aria-pressed={previewMode}
            className={previewMode ? 'btn-sm' : 'secondary btn-sm'}
            onClick={() => setPreviewMode(true)}
          >
            <Eye size={14} aria-hidden /> Preview
          </button>
          <button
            type="button"
            className="secondary btn-sm"
            onClick={() => {
              setIoText(JSON.stringify(fields, null, 2));
              setIoStatus('');
              setIoOpen(v => !v);
            }}
          >
            <Upload size={14} aria-hidden /> Import / export
          </button>
        </div>

        {presetKeys.length > 0 && (
          <div className="fb-presets">
            <select
              aria-label="Choose a form template preset"
              value={selectedPreset}
              onChange={e => setSelectedPreset(e.target.value)}
            >
              <option value="">Load ready-made template…</option>
              {presetKeys.map(key => (
                <option key={key} value={key}>
                  {PRESET_LABELS[key] || key}
                </option>
              ))}
            </select>
            <button
              type="button"
              className="secondary btn-sm"
              disabled={!selectedPreset || fields.length + (presets[selectedPreset]?.length ?? 0) > maxFields}
              onClick={() => applyPreset(false)}
            >
              <Sparkles size={14} aria-hidden /> Add template
            </button>
            <button
              type="button"
              className="secondary btn-sm"
              disabled={!selectedPreset || !fields.length}
              onClick={() => applyPreset(true)}
            >
              Replace
            </button>
          </div>
        )}
      </div>

      {ioOpen && (
        <div className="fb-card">
          <div className="fb-card-head">
            <strong>Form definition (JSON)</strong>
            <div className="actions">
              <button type="button" className="secondary btn-sm" onClick={exportSchemaJson}>
                <Download size={14} aria-hidden /> Copy JSON
              </button>
              <button type="button" className="btn-sm" onClick={importSchemaJson}>
                Load JSON into builder
              </button>
            </div>
          </div>
          <textarea aria-label="Form definition JSON"
            rows={5}
            value={ioText}
            onChange={e => setIoText(e.target.value)}
            placeholder="Paste exported Invictus form JSON here..."
          />
          {ioStatus && <small role="status">{ioStatus}</small>}
        </div>
      )}

      {!previewMode ? (
        <>
          {fields.length === 0 ? (
            <div className="fb-empty">
              <p>
                <strong>Start with a question</strong>
                Pick a field below or add a ready-made template.
              </p>
            </div>
          ) : (
            <div className="fb-list">
              {fields.map((field, index) => {
                const candidateParents = fields.filter(
                  (cand, candIdx) => (candIdx < index || cand.id === field.condition?.fieldId) && cand.type !== 'SECTION',
                );
                const parentField = field.condition?.fieldId
                  ? fields.find(f => f.id === field.condition!.fieldId)
                  : undefined;
                return (
                  <div className="fb-card" data-question={field.id} key={field.id} data-section-card={field.type === 'SECTION' ? 'true' : undefined}>
                    <div className="fb-card-head">
                      <span className="pill pill-mono">
                        {field.type === 'SECTION' ? 'Section' : `Q${index + 1}`}
                      </span>
                      <select
                        aria-label="Question type"
                        value={field.type}
                        onChange={e => switchType(index, e.target.value as FieldType)}
                      >
                        {FIELD_TYPES.map(ft => (
                          <option key={ft.type} value={ft.type}>
                            {ft.label}
                          </option>
                        ))}
                      </select>
                      <div className="fb-card-actions">
                        <button
                          type="button"
                          className="ui-icon-button"
                          aria-label="Move up"
                          disabled={index === 0}
                          onClick={() => moveField(index, -1)}
                        >
                          <ArrowUp size={15} />
                        </button>
                        <button
                          type="button"
                          className="ui-icon-button"
                          aria-label="Move down"
                          disabled={index === fields.length - 1}
                          onClick={() => moveField(index, 1)}
                        >
                          <ArrowDown size={15} />
                        </button>
                        <button
                          type="button"
                          className="ui-icon-button"
                          aria-label="Duplicate question" disabled={fields.length >= maxFields}
                          onClick={() => duplicateField(index)}
                        >
                          <Copy size={15} />
                        </button>
                        <button
                          type="button"
                          className="ui-icon-button fb-danger-icon"
                          aria-label="Delete question"
                          onClick={() => removeField(index)}
                        >
                          <Trash2 size={15} />
                        </button>
                      </div>
                    </div>

                    <div className="fb-card-body">
                      <div className="form-row">
                        <label className="field">
                          {field.type === 'SECTION' ? 'Section title' : 'Question label'}
                          <input
                            value={field.label}
                            maxLength={160}
                            onChange={e => updateField(index, { label: e.target.value })}
                          />
                        </label>
                        {field.type !== 'SECTION' && (
                          <label className="field">
                            Helper text / instructions (optional)
                            <input
                              value={field.helpText}
                              maxLength={400}
                              placeholder="Displayed below the question"
                              onChange={e => updateField(index, { helpText: e.target.value })}
                            />
                          </label>
                        )}
                      </div>

                      {field.type === 'SECTION' && (
                        <label className="field">
                          Section description (optional)
                          <input
                            value={field.helpText}
                            maxLength={400}
                            placeholder="Explain this part of the form"
                            onChange={e => updateField(index, { helpText: e.target.value })}
                          />
                        </label>
                      )}

                      {(field.type === 'SHORT_TEXT' ||
                        field.type === 'PARAGRAPH' ||
                        field.type === 'URL' ||
                        field.type === 'EMAIL' ||
                        field.type === 'PHONE' ||
                        field.type === 'NUMBER') && (
                        <div className="form-row">
                          <label className="field">
                            Placeholder (optional)
                            <input
                              value={field.placeholder}
                              maxLength={120}
                              onChange={e => updateField(index, { placeholder: e.target.value })}
                            />
                          </label>
                          {field.type === 'NUMBER' ? (
                            <div className="fb-inline-pair">
                              <label className="field">
                                Min value
                                <input
                                  type="number" step="any"
                                  value={field.minNumber ?? ''}
                                  onChange={e =>
                                    updateField(index, {
                                      minNumber: e.target.value === '' ? null : Number(e.target.value),
                                    })
                                  }
                                />
                              </label>
                              <label className="field">
                                Max value
                                <input
                                  type="number" step="any"
                                  value={field.maxNumber ?? ''}
                                  onChange={e =>
                                    updateField(index, {
                                      maxNumber: e.target.value === '' ? null : Number(e.target.value),
                                    })
                                  }
                                />
                              </label>
                            </div>
                          ) : (
                            (field.type === 'SHORT_TEXT' || field.type === 'PARAGRAPH') && (
                              <div className="fb-inline-pair">
                                <label className="field">
                                  Min chars
                                  <input
                                    type="number"
                                    min={0}
                                    value={field.minLength ?? ''}
                                    onChange={e =>
                                      updateField(index, {
                                        minLength: e.target.value === '' ? null : Number(e.target.value),
                                      })
                                    }
                                  />
                                </label>
                                <label className="field">
                                  Max chars
                                  <input
                                    type="number"
                                    min={1}
                                    max={4000}
                                    value={field.maxLength ?? ''}
                                    onChange={e =>
                                      updateField(index, {
                                        maxLength: e.target.value === '' ? null : Number(e.target.value),
                                      })
                                    }
                                  />
                                </label>
                              </div>
                            )
                          )}
                        </div>
                      )}

                      {field.type === 'SHORT_TEXT' && (
                        <div className="form-row">
                          <label className="field">
                            Format validation preset / Regex (optional)
                            <select
                              value={
                                REGEX_PRESETS.some(p => p.pattern === field.pattern) ? field.pattern : '__custom__'
                              }
                              onChange={e => {
                                const val = e.target.value;
                                if (val === '__custom__') {
                                  e.currentTarget.closest('.form-row')?.querySelector('input')?.focus();
                                  return;
                                }
                                const preset = REGEX_PRESETS.find(p => p.pattern === val);
                                updateField(index, {
                                  pattern: val,
                                  patternHint: preset?.hint ?? '',
                                });
                              }}
                            >
                              {REGEX_PRESETS.map(p => (
                                <option key={p.label} value={p.pattern}>
                                  {p.label}
                                </option>
                              ))}
                              <option value="__custom__">Custom regex pattern</option>
                            </select>
                          </label>
                          <div className="fb-inline-pair">
                            <label className="field">
                              Regex
                              <input
                                value={field.pattern}
                                maxLength={120}
                                placeholder="e.g. ^[A-Z0-9]{6}$"
                                onChange={e => updateField(index, { pattern: e.target.value })}
                              />
                            </label>
                            <label className="field">
                              Error hint
                              <input
                                value={field.patternHint}
                                maxLength={140}
                                placeholder="Message if pattern fails"
                                onChange={e => updateField(index, { patternHint: e.target.value })}
                              />
                            </label>
                          </div>
                        </div>
                      )}

                      {(field.type === 'SINGLE_CHOICE' ||
                        field.type === 'DROPDOWN' ||
                        field.type === 'CHECKBOXES') && (
                        <div className="fb-options">
                          {field.type === 'CHECKBOXES' && (
                            <div className="fb-inline-pair">
                              <label className="field">Minimum choices
                                <input type="number" min={0} max={31} value={field.minLength ?? ''}
                                  onChange={e => updateField(index, { minLength: e.target.value === '' ? null : Number(e.target.value) })} />
                              </label>
                              <label className="field">Maximum choices
                                <input type="number" min={1} max={31} value={field.maxLength ?? ''}
                                  onChange={e => updateField(index, { maxLength: e.target.value === '' ? null : Number(e.target.value) })} />
                              </label>
                            </div>
                          )}
                          <span className="fb-sublabel">Options</span>
                          {field.options.map((opt, optIdx) => (
                            <div className="fb-option-row" key={optIdx}>
                              <input
                                value={opt}
                                maxLength={120}
                                aria-label={`Option ${optIdx + 1}`}
                                onChange={e => {
                                  const next = [...field.options];
                                  next[optIdx] = e.target.value;
                                  updateField(index, { options: next });
                                }}
                              />
                              <button
                                type="button"
                                className="ui-icon-button"
                                aria-label="Remove option"
                                disabled={field.options.length <= 1}
                                onClick={() =>
                                  updateField(index, {
                                    options: field.options.filter((_, j) => j !== optIdx),
                                  })
                                }
                              >
                                <Trash2 size={14} />
                              </button>
                            </div>
                          ))}
                          <div className="actions">
                            <button
                              type="button"
                              className="secondary btn-sm" disabled={field.options.length >= 30}
                              onClick={() =>
                                updateField(index, {
                                  options: [...field.options, `Option ${field.options.length + 1}`],
                                })
                              }
                            >
                              <Plus size={14} /> Add option
                            </button>
                            {(field.type === 'SINGLE_CHOICE' || field.type === 'CHECKBOXES') && (
                              <label className="fb-check-inline">
                                <input
                                  type="checkbox"
                                  checked={field.allowOther}
                                  onChange={e => updateField(index, { allowOther: e.target.checked })}
                                />
                                Allow &ldquo;Other (specify)&rdquo;
                              </label>
                            )}
                          </div>
                        </div>
                      )}

                      {field.type === 'FILE_UPLOAD' && (
                        <div className="fb-file-settings">
                          <div className="fb-file-presets">
                            <span className="fb-sublabel">Accepted file formats</span>
                            <div className="actions">
                              <button
                                type="button"
                                className="secondary btn-sm"
                                onClick={() =>
                                  updateField(index, {
                                    fileConfig: {
                                      allowedExtensions: ['pdf', 'ppt', 'pptx'],
                                      maxSizeMb: field.fileConfig?.maxSizeMb ?? 15,
                                    },
                                  })
                                }
                              >
                                Decks (PDF / PPT / PPTX)
                              </button>
                              <button
                                type="button"
                                className="secondary btn-sm"
                                onClick={() =>
                                  updateField(index, {
                                    fileConfig: {
                                      allowedExtensions: ['pdf', 'doc', 'docx'],
                                      maxSizeMb: field.fileConfig?.maxSizeMb ?? 10,
                                    },
                                  })
                                }
                              >
                                Docs (PDF / DOCX)
                              </button>
                              <button
                                type="button"
                                className="secondary btn-sm"
                                onClick={() =>
                                  updateField(index, {
                                    fileConfig: {
                                      allowedExtensions: ['png', 'jpg', 'jpeg', 'webp'],
                                      maxSizeMb: field.fileConfig?.maxSizeMb ?? 10,
                                    },
                                  })
                                }
                              >
                                Images
                              </button>
                            </div>
                          </div>
                          <div className="fb-ext-grid">
                            {FILE_EXTENSIONS.map(ext => {
                              const active = field.fileConfig?.allowedExtensions.includes(ext) ?? false;
                              return (
                                <label className="fb-ext-pill" key={ext}>
                                  <input
                                    type="checkbox"
                                    checked={active}
                                    onChange={() => toggleExtension(index, ext)}
                                  />
                                  .{ext.toUpperCase()}
                                </label>
                              );
                            })}
                          </div>
                          <label className="field fb-max-mb">
                            Max file size (MB)
                            <select
                              value={field.fileConfig?.maxSizeMb ?? 15}
                              onChange={e =>
                                updateField(index, {
                                  fileConfig: {
                                    allowedExtensions: field.fileConfig?.allowedExtensions ?? ['pdf', 'ppt', 'pptx'],
                                    maxSizeMb: Number(e.target.value),
                                  },
                                })
                              }
                            >
                              {Array.from({ length: 25 }, (_, i) => i + 1).map(mb => (
                                <option key={mb} value={mb}>
                                  Up to {mb} MB
                                </option>
                              ))}
                            </select>
                          </label>
                        </div>
                      )}

                      {field.type === 'LINEAR_SCALE' && (
                        <div className="form-row">
                          <div className="fb-inline-pair">
                            <label className="field">
                              From
                              <select
                                value={field.scaleConfig?.min ?? 1}
                                onChange={e =>
                                  updateField(index, {
                                    scaleConfig: {
                                      min: Number(e.target.value),
                                      max: Math.max(field.scaleConfig?.max ?? 5, Number(e.target.value) + 1),
                                      minLabel: field.scaleConfig?.minLabel ?? '',
                                      maxLabel: field.scaleConfig?.maxLabel ?? '',
                                    },
                                  })
                                }
                              >
                                <option value={0}>0</option>
                                <option value={1}>1</option>
                              </select>
                            </label>
                            <label className="field">
                              To
                              <select
                                value={field.scaleConfig?.max ?? 5}
                                onChange={e =>
                                  updateField(index, {
                                    scaleConfig: {
                                      min: field.scaleConfig?.min ?? 1,
                                      max: Number(e.target.value),
                                      minLabel: field.scaleConfig?.minLabel ?? '',
                                      maxLabel: field.scaleConfig?.maxLabel ?? '',
                                    },
                                  })
                                }
                              >
                                {Array.from({ length: 10 }, (_, i) => i + 1).filter(n => n > (field.scaleConfig?.min ?? 1)).map(n => (
                                  <option key={n} value={n}>
                                    {n}
                                  </option>
                                ))}
                              </select>
                            </label>
                          </div>
                          <div className="fb-inline-pair">
                            <label className="field">
                              Low label
                              <input
                                value={field.scaleConfig?.minLabel ?? ''}
                                maxLength={40}
                                placeholder="e.g. Beginner"
                                onChange={e =>
                                  updateField(index, {
                                    scaleConfig: {
                                      min: field.scaleConfig?.min ?? 1,
                                      max: field.scaleConfig?.max ?? 5,
                                      minLabel: e.target.value,
                                      maxLabel: field.scaleConfig?.maxLabel ?? '',
                                    },
                                  })
                                }
                              />
                            </label>
                            <label className="field">
                              High label
                              <input
                                value={field.scaleConfig?.maxLabel ?? ''}
                                maxLength={40}
                                placeholder="e.g. Expert"
                                onChange={e =>
                                  updateField(index, {
                                    scaleConfig: {
                                      min: field.scaleConfig?.min ?? 1,
                                      max: field.scaleConfig?.max ?? 5,
                                      minLabel: field.scaleConfig?.minLabel ?? '',
                                      maxLabel: e.target.value,
                                    },
                                  })
                                }
                              />
                            </label>
                          </div>
                        </div>
                      )}

                      {field.type !== 'SECTION' && (
                        <div className="fb-card-footer">
                          <label className="fb-check-inline">
                            <input
                              type="checkbox"
                              checked={field.required}
                              onChange={e => updateField(index, { required: e.target.checked })}
                            />
                            Required
                          </label>

                          {candidateParents.length > 0 && (
                            <div className="fb-condition">
                              <label className="fb-check-inline">
                                <input
                                  type="checkbox"
                                  checked={Boolean(field.condition?.fieldId)}
                                  onChange={e =>
                                    updateField(index, {
                                      condition: e.target.checked
                                        ? {
                                            fieldId: candidateParents[0].id,
                                            operator: candidateParents[0].options.length ? 'EQUALS' : 'NOT_EMPTY',
                                            value: candidateParents[0].options[0] ?? '',
                                          }
                                        : null,
                                    })
                                  }
                                />
                                <GitBranch size={14} aria-hidden /> Conditional logic
                              </label>

                              {field.condition?.fieldId && (
                                <div className="fb-condition-controls">
                                  <select
                                    aria-label="Condition question"
                                    value={field.condition.fieldId}
                                    onChange={e => {
                                      const nextParent = fields.find(f => f.id === e.target.value);
                                      updateField(index, {
                                        condition: {
                                          ...field.condition!,
                                          fieldId: e.target.value,
                                          value: nextParent?.options[0] ?? field.condition!.value,
                                        },
                                      });
                                    }}
                                  >
                                    {candidateParents.map(parent => (
                                      <option key={parent.id} value={parent.id}>
                                        {parent.label}
                                      </option>
                                    ))}
                                  </select>
                                  <select
                                    aria-label="Condition operator"
                                    value={field.condition.operator}
                                    onChange={e =>
                                      updateField(index, {
                                        condition: {
                                          ...field.condition!,
                                          operator: e.target.value as ConditionOperator,
                                        },
                                      })
                                    }
                                  >
                                    <option value="EQUALS">equals</option>
                                    <option value="NOT_EQUALS">does not equal</option>
                                    <option value="CONTAINS">contains</option>
                                    <option value="NOT_EMPTY">is answered</option>
                                  </select>
                                  {field.condition.operator !== 'NOT_EMPTY' &&
                                    (parentField && parentField.options.length > 0 && !parentField.allowOther && field.condition.operator !== 'CONTAINS' ? (
                                      <select
                                        aria-label="Condition value"
                                        value={field.condition.value}
                                        onChange={e =>
                                          updateField(index, {
                                            condition: { ...field.condition!, value: e.target.value },
                                          })
                                        }
                                      >
                                        {!parentField.options.includes(field.condition.value) && <option value={field.condition.value}>Choose a value…</option>}
                                        {parentField.options.map((opt, i) => (
                                          <option key={i} value={opt}>
                                            {opt}
                                          </option>
                                        ))}
                                      </select>
                                    ) : (
                                      <input
                                        aria-label="Condition value"
                                        placeholder="Expected value"
                                        value={field.condition.value}
                                        onChange={e =>
                                          updateField(index, {
                                            condition: { ...field.condition!, value: e.target.value },
                                          })
                                        }
                                      />
                                    ))}
                                </div>
                              )}
                            </div>
                          )}
                        </div>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          )}

          <div className="fb-palette">
            <span className="fb-sublabel">Add field</span>
            <div className="fb-palette-grid">
              {FIELD_TYPES.map(ft => {
                const Icon = ft.icon;
                return (
                  <button
                    key={ft.type}
                    type="button"
                    className="secondary btn-sm fb-palette-btn" disabled={fields.length >= maxFields}
                    onClick={() => addField(ft.type)}
                  >
                    <Icon size={14} aria-hidden /> {ft.label}
                  </button>
                );
              })}
            </div>
          </div>
        </>
      ) : (
        <FormPreview key={serialized} fields={fields} uid={uid} />
      )}
    </div>
  );
}

// Preview controls belong to a separate form. Test answers and files never enter the organiser's POST.
function FormPreview({ fields, uid }: { fields: FormField[]; uid: string }) {
  const preview = useRef<HTMLDivElement>(null);
  const form = useRef<HTMLFormElement>(null);
  const [valid, setValid] = useState(false);
  useLayoutEffect(() => {
    preview.current?.dispatchEvent(new CustomEvent('invictus:preview', { bubbles: true }));
  }, []);
  return (
    <div className="fb-preview" ref={preview} onChange={() => setValid(false)}>
      {createPortal(<form id={uid} ref={form} onSubmit={e => e.preventDefault()} />, document.body)}
      <small>{fields.length ? 'Try the form here. Preview answers and files stay on this page.' : 'Add questions to see a preview.'}</small>
      {fields.map((field, index) => {
        const id = uid + '-' + index;
        const input = { id, form: uid, name: id, required: field.required, placeholder: field.placeholder };
        const textLimit = field.maxLength ?? (field.type === 'PARAGRAPH' ? 2000 : 240);
        const scale = field.scaleConfig;
        const file = field.fileConfig;
        const types: Record<string, string> = { EMAIL: 'email', PHONE: 'tel', URL: 'url', NUMBER: 'number', DATE: 'date', TIME: 'time' };
        const multi = field.type === 'CHECKBOXES';
        return (
          <div key={field.id} className={field.type === 'SECTION' ? 'dynamic-section' : 'field dynamic-field'}
               data-field-id={field.id} data-field-type={field.type} data-required={String(field.required)}
               data-min-choices={field.minLength} data-max-choices={field.maxLength}
               data-condition-field={field.condition?.fieldId} data-condition-op={field.condition?.operator}
               data-condition-value={field.condition?.value}>
            {field.type === 'SECTION' ? <h3>{field.label}</h3> :
              <label className="dynamic-label" htmlFor={id} id={id + '-label'}>
                {field.label}{field.required && <span className="req-mark"> *</span>}
              </label>}
            {field.helpText && <small>{field.helpText}</small>}
            {field.type === 'SECTION' ? null : field.type === 'PARAGRAPH' ? (
              <textarea {...input} rows={3} minLength={field.minLength ?? undefined} maxLength={textLimit} />
            ) : field.type === 'DROPDOWN' ? (
              <select {...input}>
                <option value="">Select an option…</option>
                {field.options.map((opt, i) => <option key={i} value={opt}>{opt}</option>)}
              </select>
            ) : multi || field.type === 'SINGLE_CHOICE' ? (
              <>
                <div className="choice-list" role="group" aria-labelledby={id + '-label'}>
                  {[...field.options, ...(field.allowOther ? ['__other__'] : [])].map((opt, i) => (
                    <label className="choice-item" key={i}>
                      <input form={uid} id={i === 0 ? id : undefined} name={id} type={multi ? 'checkbox' : 'radio'}
                             required={field.required && !multi && i === 0} value={opt} />
                      <span>{opt === '__other__' ? 'Other (please specify)' : opt}</span>
                    </label>
                  ))}
                </div>
                {field.allowOther && <div data-other-wrap hidden>
                  <input form={uid} type="text" maxLength={160} placeholder="Specify your answer" aria-label="Specify your answer" />
                </div>}
              </>
            ) : field.type === 'AGREEMENT' ? (
              <label className="choice-item"><input {...input} type="checkbox" /> I agree / confirm</label>
            ) : scale ? (
              <div className="scale-row" role="group" aria-labelledby={id + '-label'}>
                <small>{scale.minLabel}</small>
                <div className="scale-options">
                  {Array.from({ length: scale.max - scale.min + 1 }, (_, i) =>
                    <label className="scale-chip" key={i}>
                      <input form={uid} id={i === 0 ? id : undefined} name={id} type="radio" value={i + scale.min}
                             required={field.required && i === 0} />
                      <span>{i + scale.min}</span>
                    </label>
                  )}
                </div>
                <small>{scale.maxLabel}</small>
              </div>
            ) : file ? (
              <div className="file-dropzone" data-file-dropzone data-max-mb={file.maxSizeMb}
                   data-allowed-ext={file.allowedExtensions.join(',')}>
                <input {...input} type="file" accept={file.allowedExtensions.map(ext => '.' + ext).join(',')} />
                <small>{file.allowedExtensions.join(', ').toUpperCase()} · up to {file.maxSizeMb} MB</small>
                <span className="file-status" data-file-status role="status" />
              </div>
            ) : (
              <input {...input} type={types[field.type] ?? 'text'} min={field.minNumber ?? undefined}
                     max={field.maxNumber ?? undefined} step={field.type === 'NUMBER' ? 'any' : undefined}
                     maxLength={field.type === 'PHONE' ? 20 : field.type === 'URL' ? 600 : field.type === 'EMAIL' ? 180 : textLimit}
                     minLength={field.minLength ?? undefined} title={field.patternHint}
                     pattern={field.type === 'URL' ? '[Hh][Tt][Tt][Pp][Ss]://.+' : field.pattern || undefined} />
            )}
          </div>
        );
      })}
      {!!fields.length && <div className="actions">
        <button type="button" className="secondary" onClick={() => setValid(!!form.current?.reportValidity())}>Check answers</button>
        <span className="file-status" role="status">{valid && 'Browser checks passed.'}</span>
      </div>}
    </div>
  );
}
