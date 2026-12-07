#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    v.reserve(10);
    v.push_back(1);
    v.push_back(3);
    std::vector<int>::iterator it = v.begin();
    v.insert(v.begin() + 1, 2);
    assert(*it == 1);
    return 0;
}
