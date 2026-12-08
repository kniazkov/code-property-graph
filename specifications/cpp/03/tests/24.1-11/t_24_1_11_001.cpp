#include <cassert>
#include <vector>

int main() {
    typedef std::vector<int> X;
    X v(1, 1);
    const X a = v;
    const X& b = a;
    X::difference_type n = a.end() - a.begin();
    assert(n == 1);
    assert(a.begin() == b.begin());
    return 0;
}
