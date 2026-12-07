#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.push_back(3);
    std::vector<int>::iterator it = v.insert(v.begin() + 1, 2);
    assert(*it == 2);
    assert(v.size() == 3);
    return 0;
}
