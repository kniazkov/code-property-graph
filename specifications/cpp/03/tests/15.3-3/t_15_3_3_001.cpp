struct Base { virtual ~Base() {} };
struct Derived : Base {};
int main() {
    bool caught = false;
    try { throw Derived(); }
    catch (Base&) { caught = true; }
    return caught ? 0 : 1;
}
