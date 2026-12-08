#include <cassert>
#include <vector>

int main() {
    std::vector<int>::iterator it;
    (void)it;
    std::vector<int> v(1, 1);
    assert(v.begin() != v.end());
    return 0;
}
