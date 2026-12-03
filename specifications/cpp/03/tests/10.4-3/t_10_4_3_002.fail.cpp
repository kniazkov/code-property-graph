struct Shape {
    virtual int area() = 0;
};

int use(Shape s) {
    return s.area();
}

int main() {
    return 0;
}
