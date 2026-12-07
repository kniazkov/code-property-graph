#include <cassert>
#include <functional>

struct X {
    int f() const {
        return 7;
    }
};

int main() {
    const X x = X();
    assert(std::mem_fun_ref(&X::f)(x) == 7);
    return 0;
}
