#include <sstream>

int main() {
    std::istringstream is("ab");
    return (is.sync() == 0) ? 0 : 1;
}
