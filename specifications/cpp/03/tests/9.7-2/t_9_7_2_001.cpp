#include <cassert>

class E {
public:
    class I {
    public:
        static int x;
        void f();
    };
};

int E::I::x = 1;
void E::I::f() { }

int main() {
    assert(E::I::x == 1);
    return 0;
}
