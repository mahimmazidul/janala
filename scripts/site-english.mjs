/**
 * Makes the English home page (/en) from site/static/index.html, with the English text already in the HTML.
 * ওয়েবসাইটের English লেখা বদলাতে site/static/index.html-এর `EN_MAP` তালিকা বদলান, এখানে কিছু লাগবে না।
 *
 * Why: the page's own script switches the text in the browser, but many search engines and link previews
 * don't run scripts and would read Bangla on the English address.
 */
import { parseHTML } from 'linkedom';

const SITE = 'https://janalabd.cv';

/** The value of `var NAME=[…];` in the page's script. */
function listInPage(html, name) {
  const m = html.match(new RegExp(`var ${name}=(\\[[\\s\\S]*?\\n    \\]);`));
  if (!m) throw new Error(`${name} not found in site/static/index.html`);
  return new Function(`return ${m[1]}`)();
}

export function englishPage(html) {
  const [, title, desc] = html.match(/en:\['([^']+)','([^']+)'\]\}\[curLang\]/) ?? [];
  if (!title) throw new Error('English title/description not found in site/static/index.html');
  const { document } = parseHTML(html);
  const one = (sel) => {
    const el = document.querySelector(sel);
    if (!el) throw new Error(`en.html: ${sel} not found`);
    return el;
  };

  // head
  const root = document.documentElement;
  root.setAttribute('lang', 'en');
  root.setAttribute('data-made-en', ''); // tells the page's script that the Bangla text isn't here
  one('title').textContent = title;
  one('link[rel="canonical"]').setAttribute('href', `${SITE}/en`);
  const metas = {
    'meta[property="og:url"]': `${SITE}/en`,
    'meta[property="og:locale"]': 'en_US',
    'meta[property="og:locale:alternate"]': 'bn_BD',
  };
  for (const s of ['property="og:title"', 'name="twitter:title"']) metas[`meta[${s}]`] = title;
  for (const s of ['name="description"', 'property="og:description"', 'name="twitter:description"']) metas[`meta[${s}]`] = desc;
  for (const s of ['property="og:image"', 'property="og:image:secure_url"', 'name="twitter:image"']) metas[`meta[${s}]`] = `${SITE}/img/share-en.jpg`;
  for (const s of ['property="og:image:alt"', 'name="twitter:image:alt"']) metas[`meta[${s}]`] = 'Janala: movies, series and live TV from your own ISP, in one app';
  for (const [sel, value] of Object.entries(metas)) one(sel).setAttribute('content', value);

  // body, the same list the page's script uses
  for (const [sel, text] of listInPage(html, 'EN_MAP')) {
    const el = document.querySelector(sel);
    if (el) el.innerHTML = text;
  }
  for (const [sel, text] of listInPage(html, 'EN_PH')) document.querySelector(sel)?.setAttribute('placeholder', text);
  for (const el of document.querySelectorAll('.rec-tag')) el.textContent = 'For You';
  for (const el of document.querySelectorAll('a[href="/tv"]')) el.setAttribute('href', '/en/guide/samsung');
  one('.hero h1').innerHTML = one('.hero h1')
    .innerHTML.replace('আপনার ISP-র সব', 'All your ISP ')
    .replace('>মুভি<', '>Movies<')
    .replace('এক <', 'in one <')
    .replace('>জানালায়<', '>Janala<');

  // search data: the FAQ, in English like the page
  const ld = one('script[type="application/ld+json"]');
  const data = JSON.parse(ld.textContent);
  for (const x of data['@graph']) {
    if (x['@type'] === 'SoftwareApplication') Object.assign(x, { description: desc, image: `${SITE}/img/share-en.jpg` });
    if (x['@type'] === 'FAQPage') {
      x.mainEntity = [...document.querySelectorAll('#faq details')].map((d) => ({
        '@type': 'Question',
        name: d.querySelector('summary').textContent.trim(),
        acceptedAnswer: { '@type': 'Answer', text: d.querySelector('p').textContent.trim() },
      }));
    }
  }
  ld.textContent = `\n${JSON.stringify(data)}\n`;
  return document.toString();
}
