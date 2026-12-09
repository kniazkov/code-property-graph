#include <sstream>

int main() {
    std::stringstream ss("abc");
    return (ss.str() == "abc") ? 0 : 1;
}
