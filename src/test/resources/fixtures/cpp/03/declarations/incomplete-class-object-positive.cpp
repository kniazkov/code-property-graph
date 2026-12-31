struct S; extern S declaration; typedef S Alias; Alias* p; extern S& ref; S& r = *p; struct S { int n; }; S ok; const S value = ok;
