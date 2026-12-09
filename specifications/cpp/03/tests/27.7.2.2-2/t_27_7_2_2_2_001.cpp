#include <sstream>

int main() {
    std::istringstream is("xyz");
    return (is.str() == "xyz") ? 0 : 1;
}
