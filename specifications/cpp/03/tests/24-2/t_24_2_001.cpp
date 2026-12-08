#include <cassert>
#include <iterator>
#include <vector>

int main() {
    std::vector<int> v(3, 1);
    std::vector<int>::iterator it = v.begin();
    std::advance(it, 2);
    assert(*it == 1);
    return 0;
}
