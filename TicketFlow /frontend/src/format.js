export const money = value => new Intl.NumberFormat('en-IN', {
  style: 'currency', currency: 'INR', maximumFractionDigits: 2,
}).format(value / 100);
export const date = value => new Date(value).toLocaleString('en-IN', {
  dateStyle: 'medium', timeStyle: 'short',
});
export const label = value => value.replaceAll('_', ' ').toLowerCase().replace(/\b\w/g, ch => ch.toUpperCase());
