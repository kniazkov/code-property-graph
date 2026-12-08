#include <cassert>
#include <vector>

int main() {
    std::vector<int> v(3, 1);
    assert(v.end() - v.begin() == 3);
    int* p = 0;
    assert(p == 0);
    return 0;
}
