#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    assert(v.size() == 0);
    v.push_back(1);
    v.push_back(2);
    assert(v.size() == 2);
    return 0;
}
