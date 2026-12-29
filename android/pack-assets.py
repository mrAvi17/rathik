from pathlib import Path
import shutil, sys
target=Path(sys.argv[1]); target.mkdir(parents=True,exist_ok=True)
for name in ("app.js","connected.js","style.css","icon.svg","sw.js"):
    shutil.copy2(name,target/name)
for directory in ("driver","mechanic","owner","assets"):
    shutil.copytree(directory,target/directory)
p=target/"app.js"
s=p.read_text(encoding="utf-8")
assert "function speak(msg){" in s and "function dictate(field){" in s
s=s.replace("function speak(msg){","function speak(msg){if(window.RathikNative){window.RathikNative.speak(msg,state.lang==='hi'?'hi-IN':'en-IN');return;}",1)
s=s.replace("function dictate(field){","function dictate(field){if(window.RathikNative){if(confirm(t('Use your phone speech service? Your voice may be processed by the speech provider.','फोन की आवाज़ सेवा इस्तेमाल करें? आपकी आवाज़ सेवा प्रदाता द्वारा प्रोसेस हो सकती है।')))window.RathikNative.dictate(field,state.lang==='hi'?'hi-IN':'en-IN');return;}",1)
s += "\nwindow.rathikNativeSpoken=(field,result)=>{if(field==='first'){chosen='other';draft.notes=result;setScreen('location')}else if(screen==='location'){capture();draft[field]=result;if(field==='location'){draft.coords=null;draft.sampleLocation=false;showExactMap=false;}render()}toast(t('Voice added','आवाज़ जोड़ी गई'))};\n"
s=s.replace('target="_blank"','target="_self"')
# Assets are already bundled; no service worker needed within native shell.
s=s.replace("if('serviceWorker' in navigator&&location.protocol!=='file:')","if(!window.RathikNative&&'serviceWorker' in navigator&&location.protocol!=='file:')")
p.write_text(s,encoding="utf-8")
(target/"index.html").write_text("""<!doctype html><html lang="hi"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Rathik practice</title><body data-role="launcher"><link rel="stylesheet" href="./style.css"><div id="app"></div><div id="toast"></div><script src="./app.js" defer></script></body></html>""",encoding="utf-8")
# Entry point uses a native, bundled launcher. Keep relative route links rooted in /assets/.
s=p.read_text(encoding="utf-8").replace('href="../driver/"','href="/assets/driver/"').replace('href="../mechanic/"','href="/assets/mechanic/"').replace('href="../owner/"','href="/assets/owner/"')
p.write_text(s,encoding="utf-8")
