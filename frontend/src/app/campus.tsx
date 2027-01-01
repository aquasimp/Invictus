import { GlassReveal } from '@/components/ui/glass-reveal';

// Original dusk panorama. Repeated details share SVG definitions across the skyline.
export function Campus() {
  return <><GlassReveal /><svg aria-hidden="true" className="campus-art" viewBox="0 0 900 360" preserveAspectRatio="xMaxYMax slice">
    <defs>
      <linearGradient id="dusk" x2="0" y2="1">
        <stop stopColor="#43379e"/><stop offset=".38" stopColor="#9367df"/>
        <stop offset=".63" stopColor="#fd95aa"/><stop offset=".84" stopColor="#ffc08d"/>
      </linearGradient>
      <linearGradient id="shade">
        <stop stopColor="#241956"/><stop offset=".48" stopColor="#322073" stopOpacity=".55"/>
        <stop offset=".8" stopColor="#372379" stopOpacity="0"/>
      </linearGradient>
      <linearGradient id="sun" x2="0" y2="1"><stop stopColor="#fffacc"/><stop offset="1" stopColor="#ffbc81"/></linearGradient>
      <pattern id="windows" width="22" height="33" patternUnits="userSpaceOnUse">
        <path fill="#f7a573" d="M4 23V10a5 5 0 0 1 10 0v13Z"/>
        <path stroke="#4a326a" strokeWidth="1.8" d="M9 4v20M3 12h12"/>
        <path stroke="#271955" strokeWidth="2" d="M1 25h16"/>
      </pattern>
      <g id="pine"><path d="M0 0l-7 19 3-1-9 17 6-2-12 19 9-3-14 21 21-4-1 12h8L3 66l21 4-14-21 9 3L7 33l6 2-9-17 3 1Z"/></g>
      <g id="turret">
        <path fill="#291e59" d="M-14 0h28v73h-28zM-16 0L-6-16l6-27 6 27L16 0z"/>
        <path fill="#60418c" d="M-14 0h9v73h-9zM-15-1l10-16 5-26-5 42z"/>
        <path fill="#ffa56f" d="M-2 11h4v14h-4zM-10 11h3v14h-3z"/>
        <path fill="#161444" d="M-16 1h32v3h-32zM-15 28h30v4h-30z"/>
      </g>
      <g id="wing">
        <path d="M0 259l24-30h157l23 30" fill="#34235f"/>
        <path d="M0 258h204v94H0z" fill="#533377"/>
        <path d="M0 262h204v66H0z" fill="url(#windows)"/>
        <path d="M0 256h204v7H0zM0 290h204v6H0z" fill="#241849"/>
        {[10,55,99,143,187].map(x=><path key={x} transform={'translate('+x+' 245)'} d="M-8 8 0-7 8 8Z" fill="#201546"/>)}
      </g>
    </defs>
    <path fill="url(#dusk)" d="M0 0h900v360H0z"/>
    {Array.from({length:85},(_,i)=><circle key={i} cx={(i*271)%902} cy={9+(i*i*87)%153} r={i%6===0?1.35:.68} fill="#fff" opacity=".8"/>)}
    <circle cx="603" cy="189" r="103" fill="#ffc3aa" opacity=".13"/>
    <circle cx="603" cy="189" r="85" fill="#ffd0a5" opacity=".18"/>
    <circle cx="603" cy="189" r="69" fill="url(#sun)"/>
    <g fill="#ffd0d2" opacity=".5">
      <path d="M310 124l65-6 12-5 49-2 36-7h56l-59 7-8 5zM750 79l36-6 19-6 37 1 58-13v17zM454 161l72-6 9-4 39 1 43 3zM710 170l70-9 20 2 36-7h64v6z"/>
      <path d="m407 183 74-4 17-6 70 1-29 4 49 1zM779 122l63-7 58 1-42 5z"/>
    </g>
    <g stroke="#39255e" strokeWidth="2" fill="none" strokeLinecap="round">
      <path d="M548 101q8-1 12 5 1-6 9-9m-44 18q6-1 9 4 2-5 7-6m43-29q6 0 8 4 3-6 9-6"/>
    </g>
    <path fill="#96559c" d="M0 237l232-38 70 18 47-9 83 23 64-20 68 25 88-37 110 12 46-21 45 11 47-12v171H0z"/>
    <path fill="#653c8d" d="M0 235l264-11 66 21 34-9 122 28 41-14 29 5 79-32 91-6 55 13 81-24 38 7v147H0z"/>
    {Array.from({length:55},(_,i)=><use key={i} href="#pine" fill="#493076" transform={'translate('+(300+i*11)+' '+(245+(i*37)%39)+') scale('+(0.5+(i%8)*.06)+')'}/>)}
    <use href="#wing" x="487"/><use href="#wing" x="704"/>
    <use href="#turret" x="495" y="228"/><use href="#turret" x="856" y="226"/>
    <g transform="translate(686 0)">
      <path d="M-47 138h94v164h-94z" fill="#362063"/>
      <path d="M-47 138h16v150h-16z" fill="#855088"/>
      <path fill="#251950" d="M-54 138l17-20 13-15L0 31l24 72 13 15 17 20z"/>
      <path fill="#5e3c92" d="M-52 138l28-35L0 31l-13 76-13 31Z"/>
      <path stroke="#221846" strokeWidth="3" d="M0 45V15"/>
      <path fill="#ffa583" d="M1 16q14-5 27 4L1 27z"/>
      <path fill="#191545" d="M-53 137H53v8H-53zM-50 198H50v8H-50z"/>
      {[-43,43].map(x=><use key={x} href="#turret" transform={'translate('+x+' 130) scale(.55)'}/>)}
      <circle cy="171" r="24" fill="#22174c"/><circle cy="171" r="18" fill="#ffcc88"/>
      <path stroke="#402559" strokeWidth="3" strokeLinecap="round" fill="none" d="M-9 166l9 5 6-10"/>
      {[-28,-14,0,14,28].map(x=><path key={x} transform={'translate('+x+' 212)'} fill="#ffac78" d="M-3 21V5L0 0l3 5v16z"/>)}
      <path d="M-75 273 0 227l75 46v87H-75Z" fill="#271852"/>
      <path d="M-79 275 0 225l79 50M-62 278H62" stroke="#82508d" strokeWidth="5" fill="none"/>
      <circle cy="258" r="9" fill="#ffc285"/>
      {[-42,-21,0,21,42].map(x=><path key={x} transform={'translate('+x+' 286)'} fill="#f39871" d="M-6 47V8q6-16 12 0v39Z"/>)}
    </g>
    <path fill="#201743" d="M0 294q280-35 494 12t406-12v66H0Z"/>
    {[408,441,470,517,551,578,785,818,846,872,900].map((x,i)=><use key={x} href="#pine" fill="#201743" transform={'translate('+x+' '+(x>800?226-i*7:260+i%3*10)+') scale('+(x>800?2.6:1.1)+')'}/>)}
    <path fill="#151238" d="M0 329q186-54 452-9t448-42v82H0Z"/>
    <path fill="url(#shade)" d="M0 0h900v360H0z"/>
  </svg></>;
}
