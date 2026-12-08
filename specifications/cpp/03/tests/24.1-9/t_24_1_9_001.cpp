#include <cassert>
#include <vector>

int main() {
    std::vector<int> v(1, 1);
    std::vector<int>::iterator a = v.begin();
    std::vector<int>::iterator b = a;
    assert(*b == 1);
    return 0;
}
