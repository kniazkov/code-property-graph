#include <cassert>
#include <string>

int main() {
    std::string a("abcdef");
    std::string b("xxcdyy");
    assert(a.compare(2, 2, b, 2, 2) == 0);
    return 0;
}
