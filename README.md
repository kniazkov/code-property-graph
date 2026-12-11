# code-property-graph
Code property graph

## Source fragments in graph JSON

A node with a fragment has a `fragment` object:

```json
{
  "source": "src/main.cpp",
  "begin": {"line": 1, "column": 1, "offset": 0},
  "end": {"line": 1, "column": 4, "offset": 3}
}
```

The range includes its beginning but excludes its end. Line and column start at
1; column and offset count UTF-16 code units, and offset starts at 0. Equal
positions represent a real zero-length fragment. A node without a fragment
omits the entire object and passes its inherited source to its children.

Inside a fragment, omitting `source` reuses the nearest ancestor's source,
while `"source": ""` explicitly starts an unnamed source. A source change
only affects that subtree. Each detached tree starts with no inherited source,
and graph edges never carry source context.

The JSON contains no source text. Reading it restores coordinates and source
names without opening source files.

## Empty child lists in graph JSON

The writer omits empty child arrays. The reader treats an omitted child tag
declared as a list as an empty list, just like an explicit `[]`. Nonempty
arrays retain their order. Missing required singleton children are still
invalid, and explicit arrays are checked by the node's builder.
