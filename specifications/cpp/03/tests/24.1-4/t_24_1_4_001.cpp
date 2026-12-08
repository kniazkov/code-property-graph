#include <cassert>
#include <vector>

int main() {
    std::vector<int> v(1, 1);
    std::vector<int>::const_iterator ci = v.begin();
    assert(*ci == 1);
    return 0;
}
