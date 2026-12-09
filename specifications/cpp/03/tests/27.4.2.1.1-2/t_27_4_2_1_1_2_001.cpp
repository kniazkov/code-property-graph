#include <ios>
#include <string>

int main() {
    std::ios_base::failure f(std::string("msg"));
    return (f.what() != 0) ? 0 : 1;
}
