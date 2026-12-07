#include <cassert>
#include <vector>

int main() {
    std::vector<int> a(1, 1);
    std::vector<int> b(1, 2);
    a.swap(b);
    assert(a[0] == 2);
    return 0;
}
