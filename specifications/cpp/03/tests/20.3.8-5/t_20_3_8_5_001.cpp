#include <cassert>
#include <functional>

struct X {
    int f() {
        return 7;
    }
};

int main() {
    X x;
    std::mem_fun_ref_t<int, X> m(&X::f);
    assert(m(x) == 7);
    return 0;
}
