#include <cassert>
#include <vector>

int main() {
    std::vector<int> a;
    a.push_back(1);
    a.push_back(2);
    std::vector<int> b(a.begin(), a.end());
    assert(b.size() == 2);
    assert(b[0] == 1 && b[1] == 2);
    return 0;
}
