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
// Si aún no ha respondido, se pregunta al bajar, al tocar algo o a los 5 s: la primera vista queda limpia
if(PIXEL){if(ok==='si')carga();else if(ok!=='no'){var pide=function(){if(!pide.ya&&!ok){pide.ya=1;$('aviso').hidden=false}};
  addEventListener('scroll',function(){if(scrollY>140)pide()},{passive:true});d.addEventListener('click',pide);setTimeout(pide,5000)}}
$('si').onclick=function(){elige('si')};$('no').onclick=function(){elige('no')};
function mide(ev,o,propio){if(window.fbq)fbq(propio?'trackCustom':'track',ev,o||{})}

/* ── Íconos ── */
[].forEach.call(d.querySelectorAll('[data-i=download]'),function(i){i.outerHTML='<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 16 6.5 10.5l1.5-1.5 3 3V3h2v9l3-3 1.5 1.5zM5 21a2 2 0 0 1-2-2v-3h2v3h14v-3h2v3a2 2 0 0 1-2 2z"/></svg>'});

/* ── Antes y después: el vídeo manda y los botones saltan ── */
var v=$('carro'),c=d.querySelector('.seg'),CORTE=2.3;
function marca(){var ya=v.currentTime>=CORTE-.03;c.classList.toggle('ya',ya);$('b0').setAttribute('aria-pressed',!ya);$('b1').setAttribute('aria-pressed',ya)}
if(v.requestVideoFrameCallback)v.requestVideoFrameCallback(function f(){marca();v.requestVideoFrameCallback(f)});else v.addEventListener('timeupdate',marca);v.addEventListener('seeked',marca);
function ve(t){v.currentTime=t;if(!quieto){var p=v.play();if(p&&p.catch)p.catch(function(){})}}
$('b0').onclick=function(){ve(0)};$('b1').onclick=function(){ve(CORTE+.05)};
if(quieto){v.removeAttribute('autoplay');v.pause()}

/* ── Temas en vivo: los mismos de la portada, cargados al acercarse ── */
var TEMAS=[
 ['arco','Arco',0,'Un arco enorme marca tu velocidad y los mantenimientos quedan siempre a la vista.','#FE3211','#3a0d05'],
 ['halo','Halo',1,'Dos apps a la vez, como el mapa y un vídeo. El fondo cambia con la hora del día.','#6f9bd1','#0b1730'],
 ['cristal','Cristal',1,'El mapa llena la pantalla y todo lo demás flota encima, en vidrio.','#6fa8dc','#1b2a44'],
 ['aurora','Aurora',0,'Luces que se mueven detrás de tarjetas translúcidas.','#7b4dff','#ff3d6e'],
 ['cockpit','Sport Cockpit',1,'Un tablero deportivo con velocímetro y mapa redondos.','#ff3b30','#1a0a08'],
 ['mirage','Mirage Glass',1,'Todo es vidrio, con la pantalla de tu celular en una ventana.','#f6a25e','#5b2a86'],
 ['cobalto','Cobalto',0,'Azul profundo y un velocímetro de aguja.','#1f4fd6','#0b1e4d'],
 ['carbono','Carbono',1,'Tu carro en grande y todo lo demás flotando sobre el mapa.','#2aa7b5','#0b2a44'],
 ['faro','Faro',1,'Tu carro visto desde arriba, con los faros encendidos.','#c9a06a','#23262c'],
 ['cards','Premium Cards',1,'Tres columnas sobrias y un reproductor que se esconde con un toque.','#5b616d','#FE3211'],
 ['clasico','Clásico',0,'Tu carro, el mapa y tu música en tres tarjetas, con 10 colores.','#FE3211','#3949ab']
],viv=null,act='arco',tocado=0,cargando=0,cola=[];
function ficha(k){var t=TEMAS.filter(function(x){return x[0]===k})[0];act=k;
  $('nombre').textContent=t[1];$('etq').textContent=t[2]?'Pruébalo 20 min gratis':'Gratis';$('etq').className=t[2]?'p':'';$('texto').textContent=t[3];$('cta2').textContent=t[2]?'Instalar y probarlo gratis':'Instalar gratis';
  $('temas').style.setProperty('--g',t[4]);
  [].forEach.call($('lista').children,function(b){var on=b.getAttribute('data-k')===k;b.setAttribute('aria-pressed',on);if(on){var l=$('lista');if(l.scrollWidth>l.clientWidth)l.scrollTo({left:b.offsetLeft-l.clientWidth/2+b.offsetWidth/2,behavior:quieto?'auto':'smooth'})}})}
TEMAS.forEach(function(t){var b=d.createElement('button'),i=d.createElement('i');b.type='button';i.style.background='linear-gradient(135deg,'+t[4]+','+t[5]+')';b.appendChild(i);b.appendChild(d.createTextNode(t[1]));b.setAttribute('data-k',t[0]);
  b.onclick=function(){tocado=1;ficha(t[0]);if(viv)viv.pon(t[0],'oscuro');else trae();mide('VerTema',{tema:t[0]},1)};$('lista').appendChild(b)});
ficha(act);
function trae(f){if(f)cola.push(f);if(window.Vivo){listo();return}if(cargando)return;cargando=1;
  var l=d.createElement('link');l.rel='stylesheet';l.href='../vivo.css';var m=d.querySelector('link[rel=stylesheet]');m.parentNode.insertBefore(l,m);
  (function sig(a){if(!a.length){l.sheet?listo():l.onload=listo;return}var s=d.createElement('script');s.src='../'+a[0];s.onload=function(){sig(a.slice(1))};d.body.appendChild(s)})(['iconos.js','vivo-textos.js','vivo.js'])}
function listo(){while(cola.length)cola.shift()()}
function monta(){if(viv)return;var h=$('vivo');h.innerHTML='';viv=Vivo.nuevo(h,{tema:act,modo:'oscuro'});
  viv.fin=function(){if(tocado){viv.escena(Vivo.temas[act].esc[0]);return}var n=(TEMAS.map(function(t){return t[0]}).indexOf(act)+1)%TEMAS.length;ficha(TEMAS[n][0]);viv.pon(act,'oscuro')}}
function cerca(el,f,m){if('IntersectionObserver' in window)new IntersectionObserver(function(e,o){if(e[e.length-1].isIntersecting){o.disconnect();f()}},{rootMargin:m||'500px'}).observe(el);else f()}
cerca($('temas'),function(){trae(monta)});
[].forEach.call(d.querySelectorAll('[data-demo]'),function(h){cerca(h,function(){trae(function(){h.innerHTML='';h.setAttribute('data-escena',h.getAttribute('data-esc'));Vivo.nuevo(h,{tema:h.getAttribute('data-demo'),modo:'oscuro'})})})});

/* ── Revisión de la pantalla: dos preguntas y solo los pasos que sirven ── */
var pasos=d.querySelectorAll('.paso'),AV={1:12,2:55,duda:35,play:100,apk:100,no:100};
function ir(k,quedo){[].forEach.call(pasos,function(p){var on=p.getAttribute('data-p')===String(k);p.hidden=!on;if(on&&!quedo)p.querySelector('h3').focus({preventScroll:true})});
  $('avance').style.width=AV[k]+'%';$('atras').hidden=k==1;$('wa').hidden=!(k==='play'||k==='apk');
  var q=$('quiz').getBoundingClientRect();if(!quedo&&(q.top<70||q.top>innerHeight*.5))scrollTo({top:scrollY+q.top-84,behavior:quieto?'auto':'smooth'});
  if(AV[k]===100)mide('RevisionPantalla',{resultado:k},1)}
$('quiz').addEventListener('click',function(e){var b=e.target.closest('[data-ir]');if(b)ir(b.getAttribute('data-ir'))});
$('atras').onclick=function(){ir(1)};

/* ── Botón fijo: se esconde cuando ya hay otro a la vista ── */
if('IntersectionObserver' in window){var en={};var ob=new IntersectionObserver(function(l){l.forEach(function(e){en[e.target.id]=e.isIntersecting||(e.target.id==='cta1'&&e.boundingClientRect.top>0)});$('fijo').classList.toggle('ver',!en.cta1&&!en.cta2&&!en.cta3&&!en.instalar&&!en.final)});
  d.querySelector('.final').id='final';['cta1','cta2','cta3','instalar','final'].forEach(function(i){ob.observe($(i))})}

/* ── Entradas suaves y números que suben, una sola vez ── */
if(!quieto&&'IntersectionObserver' in window){d.documentElement.classList.add('js');
  [].forEach.call(d.querySelectorAll('section h2,.tarjetas article,.planes article,.quiz'),function(x){x.classList.add('rv');cerca(x,function(){x.classList.add('in')},'0px 0px -8% 0px')});
  ['desc','est'].forEach(function(i){var x=$(i);cerca(x,function(){var t0=performance.now();(function f(t){var n=+x.getAttribute('data-n'),p=Math.min(1,(t-t0)/1300);x.textContent=Math.round(n*(1-Math.pow(1-p,3))).toLocaleString('es-CO');if(p<1)requestAnimationFrame(f)})(t0)},'0px')})}

/* ── Enlaces y medición ── */
// Google Play recibe de qué anuncio vino la visita (sin identificar a nadie): se ve en Play Console
var q=new URLSearchParams(location.search),g=function(k,x){return(q.get(k)||x).replace(/[^\w.\-]/g,'').slice(0,60)};
$('play').href+='&referrer='+encodeURIComponent('utm_source='+g('utm_source','meta')+'&utm_medium='+g('utm_medium','paid')+'&utm_campaign='+g('utm_campaign','pantalla')+'&utm_content='+g('utm_content','sin'));
d.addEventListener('click',function(e){var a=e.target.closest&&e.target.closest('[data-ev]');if(!a)return;var t=a.getAttribute('data-ev');if(t==='wa')mide('GuardarEnlace',{},1);else mide('Lead',{content_name:t})});
if(/FBAN|FBAV|Instagram/.test(navigator.userAgent))d.documentElement.classList.add('iab');
fetch('https://api.github.com/repos/lordnordic-debug/StradaOS/releases/latest').then(function(r){return r.json()}).then(function(r){
  var a=(r.assets||[]).filter(function(x){return/^StradaOS-[\d.]+\.apk$/.test(x.name)})[0];
  if(a){$('apk').href=a.browser_download_url;$('mb').textContent=(a.size/1048576).toFixed(1).replace('.',',')}}).catch(function(){});
fetch('../datos.json').then(function(r){return r.json()}).then(function(j){
  [['desc',j.descargas],['est',j.estrellas]].forEach(function(x){if(x[1]){$(x[0]).setAttribute('data-n',x[1]);if(quieto)$(x[0]).textContent=Number(x[1]).toLocaleString('es-CO')}})}).catch(function(){});
})();
