#include <cassert>
#include <vector>
#include <algorithm>

struct Greater {
    bool operator()(int a, int b) const { return a > b; }
};

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.push_back(3);
    v.push_back(2);
    std::sort(v.begin(), v.end(), Greater());
    assert(v[0] == 3);
    return 0;
}
