#include <cassert>
#include <vector>

int main() {
    std::vector<int> a(1, 1);
    std::vector<int> b(2, 2);
    a.swap(b);
    assert(a.size() == 2);
    assert(b.size() == 1);
    assert(a[0] == 2 && b[0] == 1);
    return 0;
}
