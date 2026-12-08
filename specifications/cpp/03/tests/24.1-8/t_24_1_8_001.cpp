#include <cassert>
#include <vector>

int main() {
    std::vector<int> v(2, 1);
    std::vector<int>::iterator it = v.begin();
    ++it;
    assert(*it == 1);
    return 0;
}
