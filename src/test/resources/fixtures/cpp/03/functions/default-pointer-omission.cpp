int f(int = 0) { return 1; }
int (*p)(int) = &f;
int bad() { return p(); }
int good() { return p(5); }
