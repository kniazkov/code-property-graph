#include <cassert>

struct S { int a; char* b; int c; };

int main() {
    S ss = { 1, "asdf" };
    assert(ss.a == 1);
    assert(ss.c == 0);
    return 0;
}
