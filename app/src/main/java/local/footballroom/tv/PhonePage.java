package local.footballroom.tv;

/** Self-contained pages served only on the paired local connection. */
final class PhonePage {
    private PhonePage(){}
    static String render(String brand,String title,String body){
        return "<!doctype html><html lang='zh-CN'><head><meta charset='utf-8'>"
            +"<meta name='viewport' content='width=device-width,initial-scale=1,viewport-fit=cover'>"
            +"<meta name='referrer' content='no-referrer'><title>"+title+" · "+brand+"</title><style>"
            +"*{box-sizing:border-box}html{color-scheme:dark;background:#09090b}"
            +"body{margin:0;padding:max(22px,env(safe-area-inset-top)) 16px max(30px,env(safe-area-inset-bottom));"
            +"color:#fafafa;font:16px/1.45 -apple-system,BlinkMacSystemFont,system-ui,sans-serif;"
            +"background:radial-gradient(ellipse at top left,#1c304a,transparent 60%);min-height:100vh}"
            +"main{max-width:460px;margin:auto;padding:20px;border:1px solid #ffffff1c;border-radius:26px;"
            +"background:#202125e8;box-shadow:0 18px 48px #0004;-webkit-backdrop-filter:blur(24px);backdrop-filter:blur(24px)}"
            +"header{display:flex;align-items:center;gap:9px;color:#b9cce4;font-size:14px;font-weight:600}"
            +"header svg{width:30px;height:30px}h1{font-size:26px;margin:14px 0 18px;line-height:1.25}"
            +"p,label,output{display:block;color:#bbc1cb;font-size:14px;line-height:1.6;overflow-wrap:anywhere}"
            +"label{margin:14px 2px 6px}output:not(:empty){color:#89c3ff;margin:8px 0}"
            +"input,button,a{display:block;min-width:0;width:100%;padding:13px;border:0;border-radius:15px;"
            +"font:inherit;text-decoration:none;color:inherit;background:#ffffff12;margin:8px 0}"
            +"input{background:#101114;border:1px solid #ffffff22}input:focus-visible,button:focus-visible{outline:2px solid #68b6ff}"
            +"button,a{text-align:center;font-weight:600;cursor:pointer;touch-action:manipulation}"
            +"form button,button.main,a,#restore{background:#006bd6;color:white;border-radius:26px}"
            +"form button{margin-top:18px}button:active,a:active{background:#fafafa;color:#111}"
            +"section{display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:7px}"
            +"section button{font-size:14px;padding:13px 1px;margin:4px 0}button[data-c=stop]{color:#ff9d99}"
            +"@media(max-width:355px){main{padding:14px}section button{font-size:13px}}"
            +"</style></head><body><main><header><svg viewBox='0 0 32 32' aria-hidden='true'>"
            +"<rect width='32' height='32' rx='9' fill='#24182f'/><path d='M5 18Q10 2 26 9L21 12Q12 8 5 18' fill='#ab78f5'/>"
            +"<path d='M27 14Q22 30 6 23L11 20Q20 24 27 14' fill='#dfbbff'/><path d='M13 11L22 16L13 21Z' fill='white'/></svg>"
            +brand+"</header><h1>"+title+"</h1>"+body+"</main></body></html>";
    }
}
