#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(10);
    v.push_back(20);
    v.push_back(30);
    assert(&v[2] == &v[0] + 2);
    return 0;
}
