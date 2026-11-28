import { useCallback, useEffect, useMemo, useState } from "react";
import { Alert, Box, Button, Card, CardContent, Chip, CssBaseline, Divider, FormControl, FormControlLabel, InputLabel, LinearProgress, List, ListItemButton, MenuItem, Select, Slider, Stack, Switch, TextField, ThemeProvider, Typography, useMediaQuery } from "@mui/material";
import { send, type Command, type Snapshot } from "./api";
import { waveTheme, type ThemeMode } from "./theme";
import tokens from "./tokens.json";

const pages = ["Overview", "Devices", "Audio", "Diagnostics", "Settings"] as const;
type Page = typeof pages[number];
const profiles = [["economy", "Economy"], ["balanced", "Balanced"], ["high", "High quality"], ["low_latency", "Low latency"], ["automatic", "Automatic"], ["custom", "Custom"]];
const metricFont = '"JetBrains Mono Variable", monospace';

function Mark() {
  return <svg width="40" height="40" viewBox="0 0 40 40" aria-hidden="true"><path d="M4 13 11 27 20 13 29 27 36 13" fill="none" stroke="#A78BFA" strokeWidth="5" strokeLinecap="round" strokeLinejoin="round"/><path d="M20 13 29 27 36 13" fill="none" stroke="#2DD4BF" strokeWidth="5" strokeLinecap="round" strokeLinejoin="round"/></svg>;
}

function Metric({label, value}: {label:string; value:string}) {
  return <Card sx={{flex: "1 1 140px"}}><CardContent><Typography color="text.secondary" variant="body2">{label}</Typography><Typography sx={{fontFamily:metricFont, fontSize:"1.3rem", mt:1}}>{value}</Typography></CardContent></Card>;
}

function initialTheme(): ThemeMode {
  const value = localStorage.getItem("wavelink.theme");
  return value === "dark" || value === "light" ? value : "system";
}

export default function App() {
  const [page,setPage] = useState<Page>("Overview");
  const [mode,setMode] = useState<ThemeMode>(initialTheme);
  const systemDark = useMediaQuery("(prefers-color-scheme: dark)");
  const dark = mode === "system" ? systemDark : mode === "dark";
  const theme = useMemo(() => waveTheme(dark), [dark]);
  const colors = dark ? tokens.dark : tokens.light;
  const compact = useMediaQuery("(max-width:850px)");
  const [snapshot,setSnapshot] = useState<Snapshot|null>(null);
  const [error,setError] = useState("");
  const [offline,setOffline] = useState(false);
  const [busy,setBusy] = useState(false);
  const [custom,setCustom] = useState({bitrate_kbps:128,frame_ms:20,buffer_ms:60});
  const [device,setDevice] = useState("");
  const [adapter,setAdapter] = useState("");
  const refresh = useCallback(async () => {
    try { setSnapshot(await send<Snapshot>("status")); setOffline(false); }
    catch { setOffline(true); setSnapshot(null); }
  }, []);
  useEffect(() => { void refresh(); const timer = window.setInterval(() => { if (!document.hidden) void refresh(); }, 1500); return () => window.clearInterval(timer); },[refresh]);
  useEffect(() => { localStorage.setItem("wavelink.theme",mode); },[mode]);
  const p = snapshot?.preferences;
  useEffect(() => { if (p) setCustom({bitrate_kbps:p.bitrate_kbps, frame_ms:p.frame_ms, buffer_ms:p.buffer_ms}); },[p?.bitrate_kbps,p?.frame_ms,p?.buffer_ms]);
  async function command(cmd:Command,arg?:unknown) {
    setBusy(true); setError("");
    try { await send(cmd,arg); await refresh(); }
    catch(e) { setError(e instanceof Error ? e.message : String(e)); }
    finally { setBusy(false); }
  }
  const backend = snapshot?.backend_ready === true;
  const connected = snapshot?.state === "streaming" || snapshot?.state === "ready";
  const unavailable = !backend || busy;
  const preferenceDisabled = !p || busy;
  const discoveryBusy = !snapshot || busy || ["scanning","pairing","connecting","hello","authorizing","negotiating","starting","streaming","stopping"].includes(snapshot.state);
  const selectedDevice = snapshot?.devices?.find(d=>d.id===device);
  const adapterIds = [...new Set((snapshot?.devices??[]).map(d=>d.id.split("/")[0]))];
  return <ThemeProvider theme={theme}><CssBaseline/><Box sx={{display:"flex",minHeight:"100vh"}}>
    <Box component="nav" aria-label="Main navigation" sx={{width:compact?76:220,flexShrink:0, bgcolor:colors.surfaceContainerLow,p:compact?1:2, borderRight:"1px solid",borderColor:"divider",display:"flex",flexDirection:"column",gap:2}}>
      <Stack direction="row" alignItems="center" spacing={1} sx={{px:compact?0:1,py:1,justifyContent:compact?"center":"start"}}><Mark/>{!compact&&<Typography sx={{fontFamily:'"Manrope Variable",sans-serif',fontWeight:800,fontSize:"1.35rem"}}>Wave<span style={{color:colors.primary}}>Link</span></Typography>}</Stack>
      <List disablePadding sx={{display:"grid",gap:1}}>{pages.map((item,index)=><ListItemButton key={item} aria-label={item} aria-current={page===item?"page":undefined} selected={page===item} onClick={()=>setPage(item)} sx={{gap:1,justifyContent:compact?"center":"start", "&.Mui-selected":{bgcolor:colors.primaryContainer,color:colors.onPrimaryContainer}}}><Typography aria-hidden="true" sx={{fontFamily:metricFont,fontSize:".8rem",opacity:.75}}>0{index+1}</Typography>{!compact&&item}</ListItemButton>)}</List>
      <Box sx={{mt:"auto",px:1}}>{!compact&&<Typography variant="caption" color="text.secondary">Your sound. Untethered.</Typography>}</Box>
    </Box>
    <Box component="main" sx={{flex:1,minWidth:0,maxWidth:1200,mx:"auto",p:{xs:2,md:4}}}>
      <Stack direction="row" justifyContent="space-between" alignItems="center" spacing={1} sx={{mb:3}}><Box><Typography variant="overline" color="text.secondary">WaveLink desktop</Typography><Typography component="h1" variant="h4">{page}</Typography></Box><Chip label={offline?"Daemon unavailable":connected?"Connected":snapshot?.state??"Disconnected"} color={connected?"success":"default"} variant="outlined"/></Stack>
      {offline&&<Alert severity="warning" action={<Button color="inherit" onClick={()=>void refresh()}>Retry</Button>} sx={{mb:2}}>Start the per-user WaveLink daemon to continue.</Alert>}
      {error&&<Alert severity="error" onClose={()=>setError("")} sx={{mb:2}}>{error}</Alert>}
      {snapshot&&!backend&&<Alert severity="info" sx={{mb:2}}>{snapshot.notice}. Discovery and OS pairing are available where BlueZ supports them; streaming is gated.</Alert>}
      {page==="Overview"&&<Stack spacing={2}>
        <Card><CardContent sx={{p:3}}><Stack direction="row" justifyContent="space-between" flexWrap="wrap" gap={2}><Box><Typography variant="overline" color="text.secondary">Speaker connection</Typography><Typography variant="h5">{snapshot?.phone??"No phone connected"}</Typography><Typography color="text.secondary" sx={{mt:1}}>Choose an authorized Android device to stream desktop audio.</Typography></Box><Mark/></Stack><Box sx={{height:52,display:"flex",alignItems:"center",my:2}}><LinearProgress aria-label="Sender audio level" variant="determinate" value={snapshot?.level==null?0:Math.max(0,Math.min(100,snapshot.level))} sx={{width:"100%",height:8,borderRadius:8}}/></Box><Typography variant="caption" color="text.secondary">Sender level: {snapshot?.level==null?"Unavailable":snapshot.level+"%"}</Typography><Stack direction="row" spacing={1} flexWrap="wrap" useFlexGap sx={{mt:2}}><Button variant="contained" onClick={()=>setPage("Devices")}>Devices</Button><Button variant="outlined" disabled={!snapshot||busy||snapshot.state==="disconnected"} onClick={()=>void command("disconnect")}>Disconnect</Button><Button disabled={unavailable||!connected} onClick={()=>void command("test_sound")}>Test sound</Button></Stack></CardContent></Card>
        <Stack direction="row" flexWrap="wrap" gap={2}><Metric label="Audio sink" value={snapshot?.sink_available?"Available":"Unavailable"}/><Metric label="Round trip" value={snapshot?.rtt_ms==null?"—":snapshot.rtt_ms+" ms"}/><Metric label="Profile" value={profiles.find(x=>x[0]===p?.profile)?.[1]??"—"}/></Stack>
        <Card><CardContent><Typography variant="h6">Speaker volume</Typography><Slider aria-label="Speaker volume" disabled={unavailable||snapshot?.volume==null} value={snapshot?.volume??0} onChangeCommitted={(_,v)=>void command("volume",v)}/><FormControlLabel control={<Switch checked={snapshot?.muted??false} disabled={unavailable||snapshot?.muted==null} onChange={(_,v)=>void command("mute",v)}/>} label="Mute"/></CardContent></Card>
      </Stack>}
      {page==="Devices"&&<Stack spacing={2}><Card><CardContent><Typography variant="h6">Find your phone</Typography><Typography color="text.secondary" sx={{my:1}}>Start listening in WaveLink on Android. Confirm matching OS pairing codes on both screens; pairing alone does not authorize streaming.</Typography><Stack spacing={2} sx={{mt:2}}>
      <FormControl fullWidth disabled={discoveryBusy}><InputLabel id="adapter-label">Bluetooth adapter</InputLabel><Select labelId="adapter-label" label="Bluetooth adapter" value={adapter} onChange={e=>setAdapter(e.target.value)}><MenuItem value="">Auto (one powered adapter)</MenuItem>{adapterIds.map(id=><MenuItem key={id} value={id}>Adapter • {id.slice(-5)}</MenuItem>)}</Select></FormControl>
      <Button variant="contained" disabled={discoveryBusy} onClick={()=>void command("scan",adapter||undefined)}>Scan for devices</Button>
      {snapshot?.state==="scanning"&&<LinearProgress aria-label="Scanning for Bluetooth devices"/>}
      {snapshot?.state==="pairing"&&<Alert severity="info">Complete the OS pairing dialog on both devices.</Alert>}
      <FormControl fullWidth disabled={!snapshot||busy}><InputLabel id="device-label">Discovered device</InputLabel><Select labelId="device-label" label="Discovered device" value={selectedDevice?device:""} onChange={e=>setDevice(e.target.value)}><MenuItem value="">Select a device</MenuItem>{(snapshot?.devices??[]).map(d=><MenuItem key={d.id} value={d.id}>{d.name||"Unnamed device"} • {d.suffix} · {d.bonded?"Bonded":d.paired?"Paired":"Not paired"}</MenuItem>)}</Select></FormControl>
      {(snapshot?.devices?.length??0)===0&&<Typography color="text.secondary">No devices in the latest snapshot. Check that Bluetooth is enabled, then scan.</Typography>}
      <Stack direction="row" flexWrap="wrap" gap={1}><Button variant="outlined" disabled={discoveryBusy||!selectedDevice?.adapter_powered||selectedDevice.bonded} onClick={()=>{if(window.confirm("Start OS pairing with this device? Verify the matching pairing code on both screens."))void command("pair",device);}}>Pair</Button><Button variant="contained" disabled={unavailable||!selectedDevice?.bonded} onClick={()=>void command("connect",device)}>Connect</Button><Button disabled={unavailable||!selectedDevice?.bonded||snapshot?.state!=="authorizing"} onClick={()=>{if(window.confirm("Approve this exact bonded phone for WaveLink audio?"))void command("authorize",device);}}>Authorize</Button><Button color="error" disabled={!selectedDevice||busy} onClick={()=>{if(window.confirm("Forget WaveLink approval for this device? The OS bond is not removed."))void command("forget",device);}}>Forget</Button></Stack></Stack></CardContent></Card></Stack>}
      {page==="Audio"&&<Stack spacing={2}><Card><CardContent><Typography variant="h6" sx={{mb:2}}>Streaming profile</Typography><FormControl fullWidth disabled={preferenceDisabled}><InputLabel id="profile-label">Profile</InputLabel><Select labelId="profile-label" label="Profile" value={p?.profile??""} onChange={e=>{if(e.target.value==="custom")void command("custom",custom);else void command("profile",e.target.value);}}>{profiles.map(([id,label])=><MenuItem key={id} value={id}>{label}</MenuItem>)}</Select></FormControl><Typography color="text.secondary" sx={{mt:2}}>48 kHz · stereo Opus · preferences take effect when the backend is connected.</Typography><Stack direction={{xs:"column",sm:"row"}} spacing={2} sx={{mt:2}}>{([["bitrate_kbps","Bitrate (kbps)",32,256],["frame_ms","Frame (ms)",10,20],["buffer_ms","Buffer (ms)",30,150]] as const).map(([key,label,min,max])=><TextField key={key} label={label} type="number" slotProps={{htmlInput:{min,max,step:key==="frame_ms"?10:1}}} value={custom[key]} disabled={preferenceDisabled} onChange={e=>setCustom(c=>({...c,[key]:Number(e.target.value)}))}/>)}</Stack><Button sx={{mt:2}} variant="outlined" disabled={preferenceDisabled||custom.bitrate_kbps<32||custom.bitrate_kbps>256||![10,20].includes(custom.frame_ms)||custom.buffer_ms<30||custom.buffer_ms>150} onClick={()=>void command("custom",custom)}>Apply custom profile</Button></CardContent></Card><Card><CardContent><Typography variant="h6">Output routing</Typography><FormControlLabel control={<Switch checked={p?.auto_route??false} disabled={preferenceDisabled} onChange={(_,v)=>void command("auto_route",v)}/>} label="Automatically make WaveLink the default output (opt in)"/><Typography color="text.secondary">Your previous output should be restored only if WaveLink still owns the default.</Typography></CardContent></Card></Stack>}
      {page==="Diagnostics"&&<Card><CardContent><Typography variant="h6">Runtime status</Typography><Stack divider={<Divider flexItem/>} spacing={1} sx={{my:2}}>{[["Daemon",offline?"Unavailable":"Running"],["Bluetooth / audio backend",backend?"Ready":"Unavailable"],["WaveLink sink",snapshot?.sink_available?"Available":"Unavailable"],["Round-trip time",snapshot?.rtt_ms==null?"Unavailable":snapshot.rtt_ms+" ms"]].map(([label,value])=><Stack key={label} direction="row" justifyContent="space-between" gap={2}><Typography color="text.secondary">{label}</Typography><Typography sx={{fontFamily:metricFont}}>{value}</Typography></Stack>)}</Stack><Button variant="outlined" disabled={!snapshot||busy} onClick={async()=>{try{const data=await send("diagnostics");const blob=new Blob([JSON.stringify(data,null,2)],{type:"application/json"});const url=URL.createObjectURL(blob);const a=document.createElement("a");a.href=url;a.download="wavelink-diagnostics.json";a.click();URL.revokeObjectURL(url);}catch(e){setError(String(e));}}}>Export diagnostics</Button></CardContent></Card>}
      {page==="Settings"&&<Stack spacing={2}><Card><CardContent><Typography variant="h6" sx={{mb:2}}>Appearance</Typography><FormControl fullWidth><InputLabel id="theme-label">Theme</InputLabel><Select labelId="theme-label" label="Theme" value={mode} onChange={e=>setMode(e.target.value as ThemeMode)}><MenuItem value="system">System</MenuItem><MenuItem value="light">Light</MenuItem><MenuItem value="dark">Dark</MenuItem></Select></FormControl></CardContent></Card><Card><CardContent><Typography variant="h6">Connection</Typography><FormControlLabel control={<Switch disabled={preferenceDisabled} checked={p?.reconnect??false} onChange={(_,v)=>void command("reconnect",v)}/>} label="Reconnect to an approved device"/><FormControlLabel control={<Switch disabled={preferenceDisabled} checked={p?.autostart??false} onChange={(_,v)=>{if(!v||window.confirm("Enable WaveLink daemon at login for this user?"))void command("autostart",v);}}/>} label="Start daemon at login"/><Divider sx={{my:2}}/><Typography color="text.secondary">Closing the window does not stop the daemon.</Typography><Button color="error" disabled={!snapshot||busy} onClick={()=>{if(window.confirm("Stop the WaveLink daemon?"))void command("shutdown");}}>Stop daemon</Button></CardContent></Card></Stack>}
    </Box></Box></ThemeProvider>;
}
