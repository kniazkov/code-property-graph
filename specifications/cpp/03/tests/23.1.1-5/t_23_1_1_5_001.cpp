#include <cassert>
#include <vector>

int main() {
    std::vector<int> v(3, 1);
    std::vector<int>::iterator it = v.begin();
    ++it;
    ++it;
    assert(*it == 1);
    return 0;
}
