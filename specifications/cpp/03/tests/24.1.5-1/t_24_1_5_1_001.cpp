#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.push_back(2);
    v.push_back(3);
    std::vector<int>::iterator it = v.begin();
    it += 2;
    assert(*it == 3);
    assert(v.end() - v.begin() == 3);
    assert(it[-2] == 1);
    return 0;
}
