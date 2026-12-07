#include <cassert>
#include <functional>

int main() {
    int a[2];
    int* p = &a[0];
    int* q = &a[1];
    std::less<int*> l;
    std::greater<int*> g;
    std::less_equal<int*> le;
    std::greater_equal<int*> ge;
    assert(l(p, q));
    assert(g(q, p));
    assert(le(p, q));
    assert(ge(q, p));
    return 0;
}
