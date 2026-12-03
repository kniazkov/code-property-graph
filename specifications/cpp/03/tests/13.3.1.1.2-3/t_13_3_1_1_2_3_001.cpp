#include <cassert>

int f1(int x) { return x + 1; }
typedef int (*fp1)(int);
struct A { operator fp1() { return f1; } };

int main() {
    A a;
    assert(a(2) == 3);
    return 0;
}
