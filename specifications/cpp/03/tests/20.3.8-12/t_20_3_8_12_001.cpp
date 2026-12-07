#include <cassert>
#include <functional>

struct X {
    int add(int v) const {
        return v + 1;
    }
};

int main() {
    const X x = X();
    std::const_mem_fun1_ref_t<int, X, int> m(&X::add);
    assert(m(x, 4) == 5);
    return 0;
}
