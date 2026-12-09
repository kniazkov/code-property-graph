#include <sstream>

int main() {
    std::istringstream is("a");
    int c = is.get();
    return (c == 'a') ? 0 : 1;
}
