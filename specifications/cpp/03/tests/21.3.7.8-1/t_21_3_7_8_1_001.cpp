#include <algorithm>
#include <cassert>
#include <string>

int main() {
    std::string a("ab");
    std::string b("cd");
    std::swap(a, b);
    assert(a == "cd");
    assert(b == "ab");
    return 0;
}
