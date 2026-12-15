local widths_by_heading = {
  ["Component Responsibility and technology Owned data Main public endpoints"] = { 0.15, 0.37, 0.22, 0.26 },
  ["ID — short title Priority Main endpoints and owning service"] = { 0.29, 0.19, 0.52 },
  ["Step Request and key data Authoritative effect"] = { 0.18, 0.30, 0.52 },
}

function Table(tbl)
  local headings = {}
  for _, cell in ipairs(tbl.head.rows[1].cells) do
    headings[#headings + 1] = pandoc.utils.stringify(cell.contents)
  end
  local widths = widths_by_heading[table.concat(headings, " ")]

  tbl = tbl:walk({
    Code = function(code)
      code.text = code.text:gsub("([/_])", "%1\226\128\139")
      return code
    end,
  })

  for index, column in ipairs(tbl.colspecs) do
    column[1] = "AlignLeft"
    if widths then
      column[2] = widths[index]
    end
  end

  return tbl
end
