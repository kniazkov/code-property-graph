#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.push_back(2);
    v.erase(v.begin());
    assert(v.size() == 1);
    return 0;
}
