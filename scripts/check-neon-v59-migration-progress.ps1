# Read-only progress metadata. Do not print statements or table data.
param([ValidateSet('neondb','neondb_v59')][string]$Database='neondb_v59')
$ErrorActionPreference='Stop'
$vault=Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml')
$up=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_USERNAME']);$pp=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_PASSWORD'])
try{
  $sql="select current_database()||'|'||(select count(*) from flyway_schema_history)||'|'||(select count(*) from flyway_schema_history where not success)||'|'||(select count(*) from pg_index i join pg_class c on c.oid=i.indrelid join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and not i.indisvalid)||'|'||(select coalesce(string_agg(c.conname,',' order by c.conname),'') from pg_constraint c join pg_namespace n on n.oid=c.connamespace where n.nspname='public' and not c.convalidated)||'|'||(select count(*) from pg_trigger t join pg_class c on c.oid=t.tgrelid join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and not t.tgisinternal and t.tgenabled='D')||'|'||(select count(*) from pg_trigger where tgname in ('promotional_salon_publication','promotional_platform_publication') and tgenabled<>'D')||'|'||(select count(*) from pg_proc p join pg_namespace n on n.oid=p.pronamespace where n.nspname='public' and p.proname='queue_promotional_publication' and p.prosrc like '%to_jsonb(new)%')"
  $p=[Diagnostics.ProcessStartInfo]::new('docker')
  foreach($arg in @('run','--rm','--pull=never','--memory','256m','-e','PGUSER','-e','PGPASSWORD','-e','PGSSLMODE=verify-full','-e','PGSSLROOTCERT=system','postgres:18-alpine','psql','-XAt','-v','ON_ERROR_STOP=1','-h','ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech','-d',$Database,'-c',$sql)){[void]$p.ArgumentList.Add($arg)}
  $p.UseShellExecute=$false;$p.RedirectStandardOutput=$true;$p.RedirectStandardError=$true
  $p.Environment['PGUSER']=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($up);$p.Environment['PGPASSWORD']=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($pp)
  $proc=[Diagnostics.Process]::Start($p);$out=$proc.StandardOutput.ReadToEndAsync();$err=$proc.StandardError.ReadToEndAsync();$proc.WaitForExit()
  if($proc.ExitCode -ne 0){throw 'Read-only progress query failed.'}
  $out.GetAwaiter().GetResult().Trim()
}finally{[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($up);[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pp)}
