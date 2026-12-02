#include <cassert>

namespace Outer {
    int i = 1;
    namespace Inner {
        void f() { i++; }
        int i = 10;
        void g() { i++; }
    }
}

int main() {
    Outer::Inner::f();
    Outer::Inner::g();
    assert(Outer::i == 2);
    assert(Outer::Inner::i == 11);
    return 0;
}
