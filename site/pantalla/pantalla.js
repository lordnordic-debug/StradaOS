/* Página de los anuncios de Meta (stradaos.org/pantalla).
   El píxel solo existe aquí y solo carga si la persona acepta. */
(function(){
'use strict';
var PIXEL='1661692961814106';   // «Píxel StradaOS pantalla», portafolio Strada OS
var d=document,$=function(i){return d.getElementById(i)},quieto=matchMedia('(prefers-reduced-motion:reduce)').matches;

/* ── Píxel ── */
var K='px_meta',ok=null;
try{ok=localStorage.getItem(K)}catch(e){}
function carga(){
  if(!PIXEL||window.fbq)return;
  !function(f,b,e,v,n,t,s){if(f.fbq)return;n=f.fbq=function(){n.callMethod?n.callMethod.apply(n,arguments):n.queue.push(arguments)};if(!f._fbq)f._fbq=n;n.push=n;n.loaded=!0;n.version='2.0';n.queue=[];t=b.createElement(e);t.async=!0;t.src=v;s=b.getElementsByTagName(e)[0];s.parentNode.insertBefore(t,s)}(window,d,'script','https://connect.facebook.net/en_US/fbevents.js');
  fbq('set','autoConfig',false,PIXEL);   // sin captura automática de botones ni formularios
  fbq('init',PIXEL);fbq('track','PageView');
}
function elige(v){ok=v;try{localStorage.setItem(K,v)}catch(e){}$('aviso').hidden=true;if(v==='si')carga()}
if(PIXEL){if(ok==='si')carga();else if(ok!=='no')$('aviso').hidden=false}
$('si').onclick=function(){elige('si')};$('no').onclick=function(){elige('no')};
function mide(ev,o,propio){if(window.fbq)fbq(propio?'trackCustom':'track',ev,o||{})}

/* ── Antes y después: el vídeo manda y los botones saltan ── */
var v=$('carro'),c=d.querySelector('.cambio'),CORTE=2.3;
function marca(){var ya=v.currentTime>=CORTE-.03;c.classList.toggle('ya',ya);$('b0').setAttribute('aria-pressed',!ya);$('b1').setAttribute('aria-pressed',ya)}
v.addEventListener('timeupdate',marca);v.addEventListener('seeked',marca);
function ve(t){v.currentTime=t;if(!quieto){var p=v.play();if(p&&p.catch)p.catch(function(){})}}
$('b0').onclick=function(){ve(0)};$('b1').onclick=function(){ve(CORTE+.05)};
if(quieto){v.removeAttribute('autoplay');v.pause()}

/* ── Temas en vivo: los mismos de la portada, cargados al acercarse ── */
var TEMAS=[
 ['arco','Arco',0,'Velocímetro grande y los mantenimientos siempre a la vista.'],
 ['halo','Halo',1,'Dos apps a la vez, como mapa y vídeo, con Android 9 o más nuevo.'],
 ['cristal','Cristal',1,'El mapa llena la pantalla y lo demás flota encima, en vidrio.'],
 ['cockpit','Sport Cockpit',1,'Tablero deportivo con la música a la izquierda.'],
 ['mirage','Mirage Glass',1,'Tarjetas de vidrio y una ventana para ver tu celular.'],
 ['aurora','Aurora',0,'Colores intensos y una barra de apps en forma de píldora.']
],viv=null,act=TEMAS[0][0],cargando=0;
function ficha(k){var t=TEMAS.filter(function(x){return x[0]===k})[0];act=k;
  $('precio').textContent=t[2]?'Premium: pruébalo 20 minutos gratis':'Incluido gratis';$('precio').className='precio'+(t[2]?' pago':'');
  $('texto').textContent=t[3]+(t[2]?' Si te gusta, cuesta alrededor de 5 USD, una sola vez.':'');
  [].forEach.call($('lista').children,function(b){b.setAttribute('aria-pressed',b.getAttribute('data-k')===k)})}
TEMAS.forEach(function(t){var b=d.createElement('button');b.type='button';b.textContent=t[1];b.setAttribute('data-k',t[0]);
  b.onclick=function(){ficha(t[0]);if(viv)viv.pon(t[0],'oscuro');else trae();mide('VerTema',{tema:t[0]},1)};$('lista').appendChild(b)});
ficha(act);
function trae(){if(cargando)return;cargando=1;
  var l=d.createElement('link');l.rel='stylesheet';l.href='../vivo.css';d.head.appendChild(l);
  (function sig(f){if(!f.length){l.sheet?monta():l.onload=monta;return}var s=d.createElement('script');s.src='../'+f[0];s.onload=function(){sig(f.slice(1))};d.body.appendChild(s)})(['iconos.js','vivo-textos.js','vivo.js'])}
function monta(){if(viv||!window.Vivo)return;var h=$('vivo');h.innerHTML='';viv=Vivo.nuevo(h,{tema:act,modo:'oscuro'})}
if('IntersectionObserver' in window)new IntersectionObserver(function(e,o){if(e[0].isIntersecting){o.disconnect();trae()}},{rootMargin:'700px'}).observe($('temas'));else trae();

/* ── Instalación según la pantalla ── */
var casos=d.querySelectorAll('[data-caso]');
[].forEach.call(casos,function(b){b.onclick=function(){var k=b.getAttribute('data-caso'),ya=b.getAttribute('aria-expanded')==='true';
  [].forEach.call(casos,function(x){var on=x===b&&!ya,p=$('caso-'+x.getAttribute('data-caso'));x.setAttribute('aria-expanded',on);p.hidden=!on;if(on)b.insertAdjacentElement('afterend',p)});
  if(!ya)mide('TipoDePantalla',{caso:k},1)}});

/* ── Botón fijo: aparece al dejar la portada y se esconde en la instalación ── */
if('IntersectionObserver' in window){var en={};var ob=new IntersectionObserver(function(l){l.forEach(function(e){en[e.target.id||e.target.className]=e.isIntersecting});$('fijo').classList.toggle('ver',!en.hero&&!en.instalar&&!en.fin)});
  ob.observe(d.querySelector('.hero'));ob.observe($('instalar'));ob.observe(d.querySelector('.fin'))}

/* ── Enlaces y medición ── */
// Google Play recibe de qué anuncio vino la visita (sin identificar a nadie): se ve en Play Console
var q=new URLSearchParams(location.search),g=function(k,x){return(q.get(k)||x).replace(/[^\w.\-]/g,'').slice(0,60)};
$('play').href+='&referrer='+encodeURIComponent('utm_source='+g('utm_source','meta')+'&utm_medium='+g('utm_medium','paid')+'&utm_campaign='+g('utm_campaign','pantalla')+'&utm_content='+g('utm_content','sin'));
d.addEventListener('click',function(e){var a=e.target.closest&&e.target.closest('[data-ev]');if(!a)return;var t=a.getAttribute('data-ev');if(t==='wa')mide('GuardarEnlace',{},1);else mide('Lead',{content_name:t})});
if(/FBAN|FBAV|Instagram/.test(navigator.userAgent))$('fb').style.display='block';
fetch('https://api.github.com/repos/lordnordic-debug/StradaOS/releases/latest').then(function(r){return r.json()}).then(function(r){
  var a=(r.assets||[]).filter(function(x){return/^StradaOS-[\d.]+\.apk$/.test(x.name)})[0];
  if(a){$('apk').href=a.browser_download_url;$('mb').textContent=(a.size/1048576).toFixed(1).replace('.',',')}}).catch(function(){});
fetch('../datos.json').then(function(r){return r.json()}).then(function(j){
  if(j.descargas)$('desc').textContent=Number(j.descargas).toLocaleString('es-CO');if(j.estrellas)$('est').textContent=Number(j.estrellas).toLocaleString('es-CO')}).catch(function(){});
})();
