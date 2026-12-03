#include <cassert>

class E {
public:
    class I {
        friend int f(I) { return 1; }
    };
};

int main() {
    E::I i;
    assert(f(i) == 1);
    return 0;
}
