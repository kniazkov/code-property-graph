#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(7);
    assert(v.size() == 1);
    v.erase(v.begin());
    assert(v.empty());
    return 0;
}
