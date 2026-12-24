typedef int T;
int bad() { return sizeof(T)[1] + 2; }
int good(int *T) { return sizeof(T)[1]; }
int unknown() { return sizeof(U)[1]; }
