typedef int T; int x; void *p;
void named(){new(T)(x); return;}
void value(){new(p)(T)(1); return;}
void unknown(){new(U)(V); return;}
void malformed(){new(T)(int*); new(T)(x)(1)+2; return;}
