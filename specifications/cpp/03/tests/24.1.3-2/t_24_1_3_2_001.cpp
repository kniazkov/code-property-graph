#include <cassert>
#include <vector>

int main() {
    std::vector<int> v;
    v.push_back(1);
    v.push_back(2);
    int s1 = 0;
    for (std::vector<int>::iterator it = v.begin(); it != v.end(); ++it) s1 += *it;
    int s2 = 0;
    for (std::vector<int>::iterator it = v.begin(); it != v.end(); ++it) s2 += *it;
    assert(s1 == 3 && s2 == 3);
    return 0;
}
