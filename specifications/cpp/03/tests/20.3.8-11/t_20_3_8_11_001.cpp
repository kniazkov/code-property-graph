#include <cassert>
#include <functional>

struct X {
    int f() const {
        return 7;
    }
};

int main() {
    const X x = X();
    std::const_mem_fun_ref_t<int, X> m(&X::f);
    assert(m(x) == 7);
    return 0;
}
