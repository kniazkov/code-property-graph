#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.push_back(2);
    v.push_back(3);
    v.erase(v.begin());
    assert(v.size() == 2);
    assert(v[0] == 2);
    return 0;
}
