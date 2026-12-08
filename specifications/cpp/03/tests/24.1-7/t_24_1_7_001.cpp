#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.push_back(2);
    v.push_back(3);
    int sum = 0;
    for (std::vector<int>::iterator it = v.begin(); it != v.end(); ++it) sum += *it;
    assert(sum == 6);
    return 0;
}
