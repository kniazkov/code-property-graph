#include <cassert>

enum BOOL { f = 0, t = 1 };
struct A { BOOL b : 1; };

int main() {
    A a;
    a.b = t;
    assert(a.b == t);
    return 0;
}
