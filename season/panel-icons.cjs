// Build-time only. Resolve original SVG coverage before AUI lays out the panel.
const sharp = require('sharp');
const fs = require('node:fs');
const path = require('node:path');
(async () => {
  const jobs = JSON.parse(fs.readFileSync(0, 'utf8'));
  for (const [name, svg, width, height] of jobs) {
    const factor = Math.max(width,height)>256 ? 3 : 12;
    const input = svg.replace('<svg ', '<svg xmlns="http://www.w3.org/2000/svg" width="'+width*factor+'" height="'+height*factor+'" ');
    await sharp(Buffer.from(input)).resize(width,height,{kernel:'lanczos3'}).png().toFile(path.join(process.argv[2],name));
  }
})().catch(e=>{console.error(e);process.exitCode=1});
