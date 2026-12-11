import { useEffect, useId, useMemo, useState } from 'react';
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
  { type: 'FILE_UPLOAD', label: 'File upload (PPT / PDF)', icon: FileUp },
  { type: 'AGREEMENT', label: 'Agreement / Consent', icon: ShieldCheck },
  { type: 'URL', label: 'HTTPS Link', icon: Link2 },
  { type: 'NUMBER', label: 'Number', icon: Hash },
  { type: 'EMAIL', label: 'Email', icon: Mail },
  { type: 'PHONE', label: 'Phone', icon: Phone },
  { type: 'DATE', label: 'Date', icon: Calendar },
  { type: 'TIME', label: 'Time', icon: Clock },
  { type: 'LINEAR_SCALE', label: 'Linear scale', icon: SlidersHorizontal },
  { type: 'SECTION', label: 'Section header', icon: Heading },
];

const FILE_EXTENSIONS = ['pdf', 'ppt', 'pptx', 'doc', 'docx', 'png', 'jpg', 'jpeg', 'webp', 'zip', 'csv', 'txt'];

const REGEX_PRESETS: { label: string; pattern: string; hint: string }[] = [
  { label: 'No pattern check', pattern: '', hint: '' },
  { label: 'College Roll / ID (e.g. 22CS045)', pattern: '^[A-Za-z0-9_-]{4,24}$', hint: 'Use 4–24 letters, digits, hyphens, or underscores.' },
  { label: 'GitHub username (@handle or handle)', pattern: '^@?[A-Za-z0-9-]{1,39}$', hint: 'Enter a valid GitHub handle (1–39 characters).' },
  { label: 'Letters & spaces only', pattern: '^[A-Za-z ]+$', hint: 'Use alphabetic characters and spaces only.' },
];

const PRESET_LABELS: Record<string, string> = {
  hackathon_registration: 'Hackathon Intake (Phone + Year + GitHub + T-Shirt + Resume PDF)',
  hackathon_team: 'Round 1 Idea Screening (Problem + Abstract + PPT/PDF Deck + Hardware Logic)',
  hackathon_submission: 'Final Evaluation Deliverables (Diagram PDF + Checklist + Scale + AI Notes)',
  campus_pitch: 'Pitch / Case Competition (Track + PPT/PDF Deck + Abstract)',
  campus_sports: 'Sports / Tournament (Jersey Size + Position + ID PDF + Emergency)',
  campus_workshop: 'Workshop Pre-Survey (Experience Scale + OS + Checklist)',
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

function evalPreviewCondition(field: FormField, all: FormField[], values: Record<string, string | string[]>): boolean {
  if (!field.condition?.fieldId) return true;
  const parent = all.find(f => f.id === field.condition!.fieldId);
  if (!parent || !evalPreviewCondition(parent, all, values)) return false;
  const raw = values[parent.id];
  const arr = Array.isArray(raw) ? raw : raw ? [raw] : [];
  if (field.condition.operator === 'NOT_EMPTY') return arr.length > 0 && arr.some(v => v.trim().length > 0);
  const target = field.condition.value.trim().toLowerCase();
  if (arr.length === 0) return field.condition.operator === 'NOT_EQUALS';
  if (field.condition.operator === 'EQUALS') return arr.some(v => v.toLowerCase() === target);
  if (field.condition.operator === 'NOT_EQUALS') return arr.every(v => v.toLowerCase() !== target);
  if (field.condition.operator === 'CONTAINS') return arr.some(v => v.toLowerCase().includes(target));
  return true;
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
  const [previewValues, setPreviewValues] = useState<Record<string, string | string[]>>({});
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

  useEffect(() => {
    schemaInput.value = JSON.stringify(fields);
    if (legacyQuestionSelector) {
      const legacyInput = document.querySelector<HTMLInputElement>(legacyQuestionSelector);
      if (legacyInput && fields.length > 0) {
        legacyInput.required = false;
      }
    }
  }, [fields, schemaInput, legacyQuestionSelector]);

  function addField(type: FieldType) {
    setFields(prev => [...prev, defaultField(type)]);
    setPreviewMode(false);
  }

  function updateField(index: number, patch: Partial<FormField>) {
    setFields(prev => prev.map((f, i) => (i === index ? { ...f, ...patch } : f)));
  }

  function switchType(index: number, nextType: FieldType) {
    setFields(prev =>
      prev.map((f, i) => {
        if (i !== index) return f;
        const hasOpts = nextType === 'SINGLE_CHOICE' || nextType === 'DROPDOWN' || nextType === 'CHECKBOXES';
        return {
          ...f,
          type: nextType,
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
    setFields(prev => {
      const copy = [...prev];
      const [item] = copy.splice(index, 1);
      copy.splice(next, 0, item);
      return copy;
    });
  }

  function duplicateField(index: number) {
    setFields(prev => {
      const source = prev[index];
      const clone: FormField = {
        ...structuredClone(source),
        id: makeId(),
        label: source.label + ' (Copy)',
      };
      const copy = [...prev];
      copy.splice(index + 1, 0, clone);
      return copy;
    });
  }

  function removeField(index: number) {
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
      const parsed = JSON.parse(ioText);
      const normalized = normalizeFields(parsed);
      if (!Array.isArray(parsed)) throw new Error('Expected a JSON array of questions.');
      setFields(normalized);
      setIoStatus(`Imported ${normalized.length} field(s). Click Save to persist.`);
      setPreviewMode(false);
    } catch {
      setIoStatus('Invalid JSON schema. Paste a valid exported form JSON array.');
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
    <div className="fb-shell">
      <div className="fb-toolbar">
        <div className="fb-mode-tabs" role="tablist" aria-label="Form builder mode">
          <button
            type="button"
            role="tab"
            aria-selected={!previewMode}
            className={!previewMode ? 'btn-sm' : 'secondary btn-sm'}
            onClick={() => setPreviewMode(false)}
          >
            <Pencil size={14} aria-hidden /> Edit questions ({fields.length})
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={previewMode}
            className={previewMode ? 'btn-sm' : 'secondary btn-sm'}
            onClick={() => setPreviewMode(true)}
          >
            <Eye size={14} aria-hidden /> Live participant preview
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
            <Upload size={14} aria-hidden /> Import / Export JSON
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
              disabled={!selectedPreset}
              onClick={() => applyPreset(false)}
            >
              <Sparkles size={14} aria-hidden /> Append template
            </button>
            <button
              type="button"
              className="secondary btn-sm"
              disabled={!selectedPreset}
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
            <strong>Reuse / Share Form Definition (JSON)</strong>
            <div className="actions">
              <button type="button" className="secondary btn-sm" onClick={exportSchemaJson}>
                <Download size={14} aria-hidden /> Copy JSON
              </button>
              <button type="button" className="btn-sm" onClick={importSchemaJson}>
                Load JSON into builder
              </button>
            </div>
          </div>
          <textarea
            rows={5}
            value={ioText}
            onChange={e => setIoText(e.target.value)}
            placeholder="Paste exported Invictus form JSON here..."
          />
          {ioStatus && <small className="file-status">{ioStatus}</small>}
        </div>
      )}

      {!previewMode ? (
        <>
          {fields.length === 0 ? (
            <div className="fb-empty">
              <p>
                No custom questions yet. Add fields below — like PPT/PDF uploads, dropdowns, checkboxes,
                agreements, regex-validated inputs, linear scales, or conditional questions — or load a preset template above.
              </p>
            </div>
          ) : (
            <div className="fb-list">
              {fields.map((field, index) => {
                const candidateParents = fields.filter(
                  (cand, candIdx) => candIdx < index && cand.type !== 'SECTION',
                );
                const parentField = field.condition?.fieldId
                  ? fields.find(f => f.id === field.condition!.fieldId)
                  : undefined;
                return (
                  <div className="fb-card" key={field.id} data-section-card={field.type === 'SECTION' ? 'true' : undefined}>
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
                          aria-label="Duplicate question"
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
                                  type="number"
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
                                  type="number"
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
                                if (val === '__custom__') return;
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
                              className="secondary btn-sm"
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
                              {[2, 5, 10, 15, 20, 25].map(mb => (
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
                                      max: field.scaleConfig?.max ?? 5,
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
                                {[3, 4, 5, 7, 10].map(n => (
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
                                            operator: 'EQUALS',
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
                                    (parentField && parentField.options.length > 0 && field.condition.operator !== 'CONTAINS' ? (
                                      <select
                                        aria-label="Condition value"
                                        value={field.condition.value}
                                        onChange={e =>
                                          updateField(index, {
                                            condition: { ...field.condition!, value: e.target.value },
                                          })
                                        }
                                      >
                                        {parentField.options.map(opt => (
                                          <option key={opt} value={opt}>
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
                    className="secondary btn-sm fb-palette-btn"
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
        <div className="fb-preview" aria-live="polite">
          {fields.length === 0 ? (
            <p className="muted">Add at least one question to preview how participants will see this form.</p>
          ) : (
            fields.map(field => {
              if (!evalPreviewCondition(field, fields, previewValues)) return null;
              if (field.type === 'SECTION') {
                return (
                  <div className="dynamic-section" key={field.id}>
                    <h3>{field.label}</h3>
                    {field.helpText && <p className="muted">{field.helpText}</p>}
                  </div>
                );
              }
              const val = previewValues[field.id];
              return (
                <div className="field dynamic-field" key={field.id}>
                  <span className="dynamic-label">
                    {field.label}
                    {field.required && <span className="req-mark"> *</span>}
                  </span>
                  {field.helpText && <small>{field.helpText}</small>}

                  {field.type === 'PARAGRAPH' ? (
                    <textarea
                      rows={3}
                      placeholder={field.placeholder}
                      value={typeof val === 'string' ? val : ''}
                      onChange={e => setPreviewValues(p => ({ ...p, [field.id]: e.target.value }))}
                    />
                  ) : field.type === 'DROPDOWN' ? (
                    <select
                      value={typeof val === 'string' ? val : ''}
                      onChange={e => setPreviewValues(p => ({ ...p, [field.id]: e.target.value }))}
                    >
                      <option value="">Select…</option>
                      {field.options.map(opt => (
                        <option key={opt} value={opt}>
                          {opt}
                        </option>
                      ))}
                    </select>
                  ) : field.type === 'SINGLE_CHOICE' ? (
                    <div className="choice-list">
                      {field.options.map(opt => (
                        <label className="choice-item" key={opt}>
                          <input
                            type="radio"
                            name={`${uid}_${field.id}`}
                            checked={val === opt}
                            onChange={() => setPreviewValues(p => ({ ...p, [field.id]: opt }))}
                          />
                          <span>{opt}</span>
                        </label>
                      ))}
                    </div>
                  ) : field.type === 'CHECKBOXES' ? (
                    <div className="choice-list">
                      {field.options.map(opt => {
                        const list = Array.isArray(val) ? val : [];
                        return (
                          <label className="choice-item" key={opt}>
                            <input
                              type="checkbox"
                              checked={list.includes(opt)}
                              onChange={e => {
                                const next = e.target.checked
                                  ? [...list, opt]
                                  : list.filter(x => x !== opt);
                                setPreviewValues(p => ({ ...p, [field.id]: next }));
                              }}
                            />
                            <span>{opt}</span>
                          </label>
                        );
                      })}
                    </div>
                  ) : field.type === 'AGREEMENT' ? (
                    <label className="choice-item">
                      <input
                        type="checkbox"
                        checked={val === 'Agreed'}
                        onChange={e =>
                          setPreviewValues(p => ({ ...p, [field.id]: e.target.checked ? 'Agreed' : '' }))
                        }
                      />
                      <span>I agree</span>
                    </label>
                  ) : field.type === 'LINEAR_SCALE' ? (
                    <div className="scale-preview">
                      <span>{field.scaleConfig?.minLabel}</span>
                      <div className="scale-pills">
                        {Array.from(
                          { length: (field.scaleConfig?.max ?? 5) - (field.scaleConfig?.min ?? 1) + 1 },
                          (_, i) => (field.scaleConfig?.min ?? 1) + i,
                        ).map(n => (
                          <button
                            key={n}
                            type="button"
                            className={val === String(n) ? 'btn-sm' : 'secondary btn-sm'}
                            onClick={() => setPreviewValues(p => ({ ...p, [field.id]: String(n) }))}
                          >
                            {n}
                          </button>
                        ))}
                      </div>
                      <span>{field.scaleConfig?.maxLabel}</span>
                    </div>
                  ) : field.type === 'FILE_UPLOAD' ? (
                    <div className="file-dropzone preview-only">
                      <FileUp size={18} aria-hidden />
                      <span>
                        Drop file here or click to browse (
                        {field.fileConfig?.allowedExtensions.map(e => '.' + e.toUpperCase()).join(', ')} · up to{' '}
                        {field.fileConfig?.maxSizeMb ?? 15} MB)
                      </span>
                    </div>
                  ) : (
                    <input
                      type={
                        field.type === 'EMAIL'
                          ? 'email'
                          : field.type === 'URL'
                            ? 'url'
                            : field.type === 'NUMBER'
                              ? 'number'
                              : field.type === 'DATE'
                                ? 'date'
                                : field.type === 'TIME'
                                  ? 'time'
                                  : 'text'
                      }
                      placeholder={field.placeholder}
                      value={typeof val === 'string' ? val : ''}
                      onChange={e => setPreviewValues(p => ({ ...p, [field.id]: e.target.value }))}
                    />
                  )}
                </div>
              );
            })
          )}
        </div>
      )}
    </div>
  );
}
