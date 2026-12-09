#include <sstream>

int main() {
    std::stringstream ss("xyz");
    return (ss.str() == "xyz") ? 0 : 1;
}
