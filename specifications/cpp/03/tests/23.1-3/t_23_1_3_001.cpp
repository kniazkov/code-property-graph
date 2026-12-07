#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(3);
    std::vector<int> w(v);
    assert(w[0] == 3);
    return 0;
}
