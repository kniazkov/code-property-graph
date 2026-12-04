#include <cassert>
#include <algorithm>
#include <vector>
#include <string>
#include <iostream>
#include <memory>

int main() {
    std::vector<int> v(1, 1);
    std::sort(v.begin(), v.end());
    assert(v[0] == 1);
    return 0;
}
