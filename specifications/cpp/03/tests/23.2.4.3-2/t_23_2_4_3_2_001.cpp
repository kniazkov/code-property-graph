#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.push_back(4);
    int src[] = {2, 3};
    v.insert(v.begin() + 1, src, src + 2);
    assert(v.size() == 4);
    assert(v[1] == 2 && v[2] == 3);
    return 0;
}
