import { useLayoutEffect, useRef, useState } from 'react';
import { Selector, SelectorOption, type SelectorOptionData } from '@astryxdesign/core/Selector';
import { ClipboardList, Flag, Layers3, PencilLine, Scale, ShieldCheck, UsersRound } from 'lucide-react';
import '@astryxdesign/core/astryx.css';
import '@astryxdesign/theme-neutral/theme.css';

const customOption = '__custom_event_type__';
const noTeamOption = '__no_team__';

export function AstryxSelector({ field }: { field: HTMLSelectElement | HTMLInputElement }) {
  const isCategory = field instanceof HTMLInputElement;
  // Custom entry detaches the native datalist. Keep the presets across renders.
  const [options] = useState(() => Array.from(isCategory ? field.list?.options ?? [] : field.options, option => ({
    value: !isCategory && option.value === '' ? noTeamOption : option.value,
    label: option.label || option.value,
    description: option.dataset.description,
  })));
  const [value, setValue] = useState(() => {
    if (isCategory && field.value && !options.some(option => option.value === field.value)) return customOption;
    return field.value || (isCategory ? undefined : noTeamOption);
  });
  const [missing, setMissing] = useState(false);
  const trigger = useRef<HTMLButtonElement>(null);
  const custom = isCategory && value === customOption;
  const label = field.labels?.[0]?.textContent?.trim() || field.name;

  useLayoutEffect(() => {
    // Keep the server-rendered control as the form's single source of submitted values.
    field.hidden = !custom;
    if (!isCategory) return;
    field.required = custom;
    if (custom) field.removeAttribute('list');
  }, [custom, field, isCategory]);

  function onChange(next: string) {
    field.value = next === customOption || next === noTeamOption ? '' : next;
    setValue(next);
    setMissing(false);
    field.dispatchEvent(new Event('input', { bubbles: true }));
    if (next === customOption) requestAnimationFrame(() => field.focus());
  }

  useLayoutEffect(() => {
    function onLabelClick(event: MouseEvent) {
      if (custom) return;
      event.preventDefault();
      trigger.current?.focus();
    }
    const fieldLabel = field.labels?.[0];
    fieldLabel?.addEventListener('click', onLabelClick);
    return () => fieldLabel?.removeEventListener('click', onLabelClick);
  }, [custom, field]);

  useLayoutEffect(() => {
    if (!isCategory) return;
    const form = field.form;
    function checkRequired(event: SubmitEvent) {
      if (field.value.trim()) return;
      event.preventDefault();
      event.stopImmediatePropagation();
      setMissing(true);
      (custom ? field : trigger.current)?.focus();
    }
    form?.addEventListener('submit', checkRequired, true);
    return () => form?.removeEventListener('submit', checkRequired, true);
  }, [custom, field, isCategory]);

  function renderOption(option: SelectorOptionData) {
    let Icon = Flag;
    if (isCategory) Icon = option.value === customOption ? PencilLine : Layers3;
    if (field.name === 'role') Icon = option.value === 'JUDGE' ? Scale : ShieldCheck;
    if (field.name === 'team') Icon = option.value === noTeamOption ? ClipboardList : UsersRound;
    return <SelectorOption icon={<Icon size={16} aria-hidden />} label={option.label} description={option.description} />;
  }

  const choices = isCategory ? [...options, {
    value: customOption,
    label: 'Custom type',
    description: 'Enter your own event category',
  }] : options;

  return <Selector
    ref={trigger}
    label={label}
    isLabelHidden
    options={choices}
    value={value}
    onChange={onChange}
    placeholder={isCategory ? 'Choose an event type' : undefined}
    status={missing ? { type: 'error', message: 'Choose or enter an event type.' } : undefined}
    width="100%"
    placement="below"
    controlClassName="invictus-selector"
    renderOption={renderOption}
    hasSearch={field.name === 'team' && options.length > 8}
  />;
}
