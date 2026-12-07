#include <cassert>
#include <functional>

int main() {
    std::equal_to<int> eq;
    std::not_equal_to<int> ne;
    std::greater<int> gt;
    std::less<int> lt;
    std::greater_equal<int> ge;
    std::less_equal<int> le;
    assert(eq(1, 1));
    assert(ne(1, 2));
    assert(gt(2, 1));
    assert(lt(1, 2));
    assert(ge(1, 1));
    assert(le(1, 1));
    return 0;
}
