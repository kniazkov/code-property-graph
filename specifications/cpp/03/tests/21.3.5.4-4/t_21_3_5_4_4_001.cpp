#include <cassert>
#include <string>

int main() {
    std::string s("ab");
    std::string t("xxXYyy");
    s.insert(1, t, 2, 2);
    assert(s == "aXYb");
    return 0;
}
