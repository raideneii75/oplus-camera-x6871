"""Preserve APK entry attributes and four-byte alignment during repacking."""
import zipfile

def extras_without_zipalign(extra):
    fields=bytearray();pos=0
    while pos+4<=len(extra):
        field_id=int.from_bytes(extra[pos:pos+2],'little')
        size=int.from_bytes(extra[pos+2:pos+4],'little');end=pos+4+size
        if end>len(extra):break
        if field_id!=0xD935:fields.extend(extra[pos:end])
        pos=end
    fields.extend(extra[pos:]);return bytes(fields)

def write_bytes(archive,filename,data,date_time=(2026,12,3,0,0,0),
                compress_type=zipfile.ZIP_DEFLATED,source_info=None):
    source=source_info or zipfile.ZipInfo(filename,date_time)
    info=zipfile.ZipInfo(filename,source.date_time)
    info.compress_type=source.compress_type if compress_type is None else compress_type
    for name in ('comment','create_system','create_version','extract_version','internal_attr','external_attr'):
        setattr(info,name,getattr(source,name))
    info.flag_bits=source.flag_bits&~0x08
    info.extra=extras_without_zipalign(source.extra)
    if info.compress_type==zipfile.ZIP_STORED:
        pad=(-(archive.fp.tell()+30+len(filename.encode('utf-8'))+len(info.extra)+4))%4
        info.extra+=b'\x35\xd9'+pad.to_bytes(2,'little')+bytes(pad)
    info.file_size=len(data)
    with archive.open(info,'w') as dest:dest.write(data)
